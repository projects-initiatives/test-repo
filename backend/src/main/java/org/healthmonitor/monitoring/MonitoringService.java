package org.healthmonitor.monitoring;

import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.healthmonitor.model.*;
import org.healthmonitor.model.contract.MonitoringDataProvider;
import org.healthmonitor.model.enums.*;
import tools.jackson.databind.json.JsonMapper;
import java.net.http.*;
import java.net.ProtocolException;
import java.net.Socket;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.logging.Logger;
import javax.net.ssl.*;
import static org.healthmonitor.monitoring.MonitorConfig.*;

@ApplicationScoped
public class MonitoringService implements MonitoringDataProvider {
    private static final Logger LOG = Logger.getLogger(MonitoringService.class.getName());
    private static final JsonMapper JSON = JsonMapper.builder().enable(tools.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
    static final int MAX_BODY_BYTES = 4 * 1024 * 1024;
    private static final int MAX_REQUESTS = 16;
    private final Semaphore permits = new Semaphore(MAX_REQUESTS, true);
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final ExecutorService cycles = Executors.newVirtualThreadPerTaskExecutor();
    private final Map<String, AtomicReference<ServiceSnapshot>> snapshots = new ConcurrentHashMap<>();
    private final Map<String, AtomicBoolean> busy = new ConcurrentHashMap<>();
    private volatile List<Service> services = List.of();
    private HttpClient secure;
    private HttpClient insecure;

    void start(@Observes StartupEvent event) {
        try {
            String configured = System.getenv("MONITOR_CONFIG_FILE");
            initialize(ConfigLoader.load(Path.of(configured == null ? "services.yaml" : configured)));
        } catch (IllegalArgumentException ex) {
            // ConfigLoader messages contain field paths and rules, not user-provided values.
            String diagnostic = ex instanceof java.nio.file.InvalidPathException ? "MONITOR_CONFIG_FILE: invalid file path" : ex.getMessage();
            LOG.severe("Monitoring configuration rejected: " + diagnostic);
            throw new IllegalStateException("Monitoring configuration rejected: " + diagnostic);
        }
    }

    synchronized void initialize(MonitorConfig config) {
        secure = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        if (config.services().stream().anyMatch(s -> !s.connection().tlsVerify())) insecure = insecureClient();
        for (Service service : config.services()) {
            var checks = service.checks().stream().map(h -> new HealthCheckResult(h.type(), h.path(), HealthOutcome.PENDING, null, null, null, null, true)).toList();
            var metrics = service.metrics().stream().map(m -> metric(m, null, MetricOutcome.PENDING, null, null, null)).toList();
            snapshots.put(service.id(), new AtomicReference<>(SnapshotEvaluator.project(snapshot(service, null, checks, metrics), SnapshotEvaluator.ALL)));
            busy.put(service.id(), new AtomicBoolean());
        }
        services = config.services();
        LOG.info("Monitoring initialized: services=" + services.size() + ", maxConcurrentRequests=" + MAX_REQUESTS);
        for (Service service : services) scheduler.scheduleAtFixedRate(() -> dispatch(service), 0, service.intervalSeconds(), TimeUnit.SECONDS);
    }

    @Override public List<ServiceSnapshot> getSnapshots(Scope scope) {
        Objects.requireNonNull(scope, "scope");
        return services.stream().map(s -> SnapshotEvaluator.project(snapshots.get(s.id()).get(), scope)).toList();
    }

    private void dispatch(Service service) {
        var flag = busy.get(service.id());
        if (!flag.compareAndSet(false, true)) return;
        try {
            cycles.submit(() -> {
                try { poll(service); }
                catch (RuntimeException ex) { LOG.warning("Unexpected polling failure service=" + service.id()); }
                finally { flag.set(false); }
            });
        } catch (RejectedExecutionException ex) { flag.set(false); }
    }

    private void poll(Service service) {
        // Each service has its own cycle. A slow service cannot block the scheduler or another service's cycle.
        List<HealthCheckResult> checks = new ArrayList<>();
        List<MetricResult> metrics = new ArrayList<>();
        for (Health h : service.checks()) {
            if (Thread.currentThread().isInterrupted()) return;
            checks.add(pollHealth(service, h));
        }
        // Metrics with the same endpoint share one scrape in each cycle.
        Map<String, Attempt> scrapes = new HashMap<>();
        for (Metric m : service.metrics()) {
            if (Thread.currentThread().isInterrupted()) return;
            metrics.add(pollMetric(m, scrapes.computeIfAbsent(m.path(), path -> request(service, path, false))));
        }
        Instant finished = Instant.now();
        var value = SnapshotEvaluator.project(snapshot(service, finished, checks, metrics), SnapshotEvaluator.ALL);
        snapshots.get(service.id()).set(value);
        LOG.info("Polling completed service=" + service.id() + " status=" + value.status());
        for (var h : checks) if (h.error() != null) LOG.warning("Health check error service=" + service.id() + " category=" + h.error().type());
        for (var m : metrics) if (m.error() != null) LOG.warning("Metric error service=" + service.id() + " metric=" + m.id() + " category=" + m.error().type());
    }

    private static ServiceSnapshot snapshot(Service s, Instant finished, List<HealthCheckResult> checks, List<MetricResult> metrics) {
        return new ServiceSnapshot(s.id(), s.name(), s.origin().toString(), s.intervalSeconds(), null, "Awaiting evaluation.", finished, finished, checks, metrics);
    }

    private record Attempt(Integer code, String body, Instant at, long duration, CheckError error) {}

    private Attempt request(Service s, String path, boolean healthCheck) {
        boolean acquired = false;
        long start = System.nanoTime();
        AtomicReference<Integer> code = new AtomicReference<>();
        CompletableFuture<HttpResponse<String>> future = null;
        try {
            permits.acquire(); acquired = true;
            start = System.nanoTime();
            var builder = HttpRequest.newBuilder(s.origin().resolve(path)).GET().timeout(Duration.ofSeconds(s.connection().timeoutSeconds()));
            var headers = s.connection().headers();
            headers.forEach(builder::header);
            // Quarkus may otherwise return OpenMetrics exemplars instead of Prometheus text.
            if (!healthCheck && headers.keySet().stream().noneMatch("Accept"::equalsIgnoreCase)) {
                builder.header("Accept", "text/plain");
            }
            var client = s.connection().tlsVerify() ? secure : insecure;
            future = client.sendAsync(builder.build(), info -> {
                // A non-HTTP status is not a representable response code in HealthCheckResult.
                int status = info.statusCode();
                if (status < 100 || status > 599) {
                    return HttpResponse.BodySubscribers.replacing("");
                }
                code.set(status);
                // Only health checks can use a 503 body. Other HTTP errors need no buffering.
                if (status != 200 && !(healthCheck && status == 503)) {
                    return HttpResponse.BodySubscribers.replacing("");
                }
                return new LimitedBodySubscriber(MAX_BODY_BYTES);
            });
            // The future completes only after the body is read, so this bounds the entire attempt.
            var response = future.get(s.connection().timeoutSeconds(), TimeUnit.SECONDS);
            if (code.get() == null) {
                return failure(null, start, ErrorType.INVALID_RESPONSE, "Invalid HTTP status");
            }
            return new Attempt(response.statusCode(), response.body(), Instant.now(), elapsed(start), null);
        } catch (TimeoutException ex) {
            return failure(code.get(), start, ErrorType.TIMEOUT, "Request timed out");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return failure(code.get(), start, ErrorType.TIMEOUT, "Request interrupted");
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof HttpTimeoutException) {
                return failure(code.get(), start, ErrorType.TIMEOUT, "Request timed out");
            }
            if (cause instanceof ProtocolException || code.get() != null) {
                return failure(code.get(), start, ErrorType.INVALID_RESPONSE, "Invalid, incomplete or oversized HTTP response");
            }
            return failure(null, start, ErrorType.UNREACHABLE, "Endpoint could not be reached");
        } catch (RuntimeException ex) {
            return failure(code.get(), start, ErrorType.UNREACHABLE, "Request could not be completed");
        } finally {
            if (future != null && !future.isDone()) future.cancel(true);
            if (acquired) permits.release();
        }
    }

    private static long elapsed(long start) { return Math.max(0, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)); }
    private static Attempt failure(Integer code, long start, ErrorType category, String message) { return new Attempt(code, null, Instant.now(), elapsed(start), new CheckError(category, message)); }

    private HealthCheckResult pollHealth(Service s, Health h) { return health(h, request(s, h.path(), true)); }
    static HealthCheckResult health(Health h, Attempt a) {
        HealthOutcome outcome = HealthOutcome.ERROR;
        CheckError error = a.error();
        if (error == null) {
            if (a.code() != 200 && a.code() != 503) error = new CheckError(ErrorType.HTTP_ERROR, "Unexpected HTTP status");
            else {
                try {
                    var data = JSON.readValue(a.body(), Map.class);
                    Object status = data == null ? null : data.get("status");
                    if ("UP".equals(status) && a.code() == 200) outcome = HealthOutcome.UP;
                    else if ("DOWN".equals(status)) outcome = HealthOutcome.DOWN;
                    else error = new CheckError(ErrorType.INVALID_RESPONSE, "Invalid or contradictory health status");
                } catch (Exception ex) { error = new CheckError(ErrorType.INVALID_RESPONSE, "Invalid health JSON"); }
            }
        }
        return new HealthCheckResult(h.type(), h.path(), outcome, a.code(), a.at(), a.duration(), error, true);
    }

    private static MetricResult pollMetric(Metric m, Attempt a) {
        if (a.error() != null) return metric(m, null, MetricOutcome.ERROR, a.at(), a.duration(), a.error());
        if (a.code() != 200) return metric(m, null, MetricOutcome.ERROR, a.at(), a.duration(), new CheckError(ErrorType.HTTP_ERROR, "Unexpected HTTP status"));
        try {
            double value = PrometheusSamples.read(a.body(), m.name());
            boolean breached = m.thresholds().stream().anyMatch(t -> SnapshotEvaluator.breached(t, value));
            MetricOutcome result = !breached ? MetricOutcome.OK : m.criticality() == CriticalityMetric.RED ? MetricOutcome.RED : MetricOutcome.AMBER;
            return metric(m, value, result, a.at(), a.duration(), null);
        } catch (PrometheusSamples.SampleException ex) {
            return metric(m, null, MetricOutcome.ERROR, a.at(), a.duration(), new CheckError(ex.type, switch (ex.type) {
                case METRIC_NOT_FOUND -> "Metric sample was not found";
                case AMBIGUOUS_METRIC -> "More than one matching metric series";
                default -> "Invalid or non-finite metric sample";
            }));
        } catch (RuntimeException ex) {
            LOG.warning("Metric processing failed metric=" + m.id());
            return metric(m, null, MetricOutcome.ERROR, a.at(), a.duration(),
                    new CheckError(ErrorType.INVALID_RESPONSE, "Metric sample could not be processed"));
        }
    }

    private static MetricResult metric(Metric m, Double value, MetricOutcome outcome, Instant at, Long duration, CheckError error) {
        return new MetricResult(m.id(), m.name(), m.path(), m.type(), value, m.unit(), m.criticality(), m.thresholds(), outcome, at, duration, error, true);
    }

    private static HttpClient insecureClient() {
        try {
            // Explicit opt-out only; the normal client uses the platform trust store and hostname checks.
            var trust = new X509ExtendedTrustManager() {
                public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                public void checkClientTrusted(X509Certificate[] c, String a) {}
                public void checkServerTrusted(X509Certificate[] c, String a) {}
                public void checkClientTrusted(X509Certificate[] c, String a, Socket s) {}
                public void checkServerTrusted(X509Certificate[] c, String a, Socket s) {}
                public void checkClientTrusted(X509Certificate[] c, String a, SSLEngine e) {}
                public void checkServerTrusted(X509Certificate[] c, String a, SSLEngine e) {}
            };
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[]{trust}, new SecureRandom());
            return HttpClient.newBuilder().sslContext(context).followRedirects(HttpClient.Redirect.NEVER).build();
        } catch (Exception ex) { throw new IllegalStateException("Could not initialize optional TLS client"); }
    }

    @PreDestroy public void stop() {
        scheduler.shutdownNow(); cycles.shutdownNow();
        if (secure != null) secure.shutdownNow();
        if (insecure != null) insecure.shutdownNow();
    }
}

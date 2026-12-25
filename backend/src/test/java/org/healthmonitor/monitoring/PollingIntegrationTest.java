package org.healthmonitor.monitoring;

import com.sun.net.httpserver.HttpServer;
import org.healthmonitor.model.Scope;
import org.healthmonitor.model.Threshold;
import org.healthmonitor.model.enums.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.healthmonitor.monitoring.MonitorConfig.*;

class PollingIntegrationTest {
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "aCcEpT")
    void onlyMetricsDefaultToPrometheusText(String headerName) throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var received = new ConcurrentHashMap<String, List<String>>();
        server.createContext("/", ex -> {
            String path = ex.getRequestURI().getPath();
            received.put(path, List.copyOf(ex.getRequestHeaders().getOrDefault("Accept", List.of())));
            reply(ex, 200, path.equals("/metrics") ? "active 1\n" : "{\"status\":\"UP\"}");
        });
        server.start();
        var monitor = new MonitoringService();
        try {
            String override = "text/plain; version=0.0.4";
            var connection = new Connection(2, true, headerName == null ? Map.of() : Map.of(headerName, override));
            var base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            var target = new Service("target", "Target", base, 60, connection,
                    List.of(new Health(HealthType.LIVENESS, "/live")), List.of(metric("active", MetricType.GAUGE)));
            monitor.initialize(new MonitorConfig(List.of(target)));
            await(() -> monitor.getSnapshots(SnapshotEvaluator.ALL).getFirst().lastCheckedAt() != null);
            assertEquals(headerName == null ? List.of() : List.of(override), received.get("/live"));
            assertEquals(List.of(headerName == null ? "text/plain" : override), received.get("/metrics"));
        } finally { monitor.stop(); server.stop(0); }
    }

    @Test void independentIntervalsTimeoutAndHttpStatus() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var executor = Executors.newCachedThreadPool();
        server.setExecutor(executor);
        var fastCalls = new AtomicInteger();
        var slowCalls = new AtomicInteger();
        server.createContext("/up", ex -> { fastCalls.incrementAndGet(); reply(ex,200,"{\"status\":\"UP\"}"); });
        server.createContext("/down", ex -> reply(ex,503,"{\"status\":\"DOWN\"}"));
        server.createContext("/contradictory", ex -> reply(ex,503,"{\"status\":\"UP\"}"));
        server.createContext("/slow", ex -> { slowCalls.incrementAndGet(); try { Thread.sleep(4000); reply(ex,200,"{\"status\":\"UP\"}"); } catch (Exception ignored) { ex.close(); } });
        server.start();
        var monitor = new MonitoringService();
        try {
            var base = URI.create("http://127.0.0.1:"+server.getAddress().getPort());
            var connection = new Connection(1,true,Map.of());
            monitor.initialize(new MonitorConfig(List.of(service("slow",base,3,connection,"/slow"),service("fast",base,1,connection,"/up"),service("down",base,20,connection,"/down"),service("bad",base,20,connection,"/contradictory"))));
            await(() -> fastCalls.get() >= 3 && monitor.getSnapshots(SnapshotEvaluator.ALL).stream().allMatch(s -> s.lastEvaluatedAt()!=null));
            var values = monitor.getSnapshots(SnapshotEvaluator.ALL);
            assertEquals(ServiceStatus.RED,values.get(0).status());
            assertEquals(ErrorType.TIMEOUT,values.get(0).healthChecks().getFirst().error().type());
            assertEquals(ServiceStatus.GREEN,values.get(1).status());
            assertEquals(HealthOutcome.DOWN,values.get(2).healthChecks().getFirst().outcome());
            assertEquals(503,values.get(2).healthChecks().getFirst().httpStatus());
            assertEquals(ErrorType.INVALID_RESPONSE,values.get(3).healthChecks().getFirst().error().type());
            assertTrue(fastCalls.get() > slowCalls.get());
        } finally { monitor.stop(); server.stop(0); executor.shutdownNow(); }
    }
    @Test void invalidStatusReplacesGreenAndLaterRecovers() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var status = new AtomicInteger(200);
        var scrapes = new AtomicInteger();
        server.createContext("/ready", ex -> reply(ex, status.get(), "{\"status\":\"UP\"}"));
        server.createContext("/live", ex -> reply(ex, 200, "{\"status\":\"UP\"}"));
        server.createContext("/metrics", ex -> {
            scrapes.incrementAndGet();
            reply(ex, 200, "errors_total 0\nactive 1\n");
        });
        server.start();
        var monitor = new MonitoringService();
        try {
            var base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            var connection = new Connection(2, true, Map.of());
            var target = new Service("target", "Target", base, 1, connection,
                    List.of(new Health(HealthType.READINESS, "/ready"), new Health(HealthType.LIVENESS, "/live")),
                    List.of(metric("errors_total", MetricType.COUNTER), metric("active", MetricType.GAUGE)));
            monitor.initialize(new MonitorConfig(List.of(target, service("other", base, 1, connection, "/live"))));
            await(() -> monitor.getSnapshots(SnapshotEvaluator.ALL).stream().allMatch(s -> s.status() == ServiceStatus.GREEN));
            var before = monitor.getSnapshots(SnapshotEvaluator.ALL);
            status.set(600);
            await(() -> monitor.getSnapshots(SnapshotEvaluator.ALL).getFirst().status() == ServiceStatus.RED);
            var failed = monitor.getSnapshots(SnapshotEvaluator.ALL).getFirst();
            var invalid = failed.healthChecks().getFirst();
            assertEquals(HealthOutcome.ERROR, invalid.outcome());
            assertEquals(ErrorType.INVALID_RESPONSE, invalid.error().type());
            assertNull(invalid.httpStatus());
            assertTrue(failed.lastCheckedAt().isAfter(before.getFirst().lastCheckedAt()));
            assertTrue(failed.reason().contains("/ready"));
            assertEquals(HealthOutcome.UP, failed.healthChecks().getLast().outcome());
            assertEquals(0d, failed.metrics().getFirst().value());
            assertEquals(1d, failed.metrics().getLast().value());
            assertTrue(failed.metrics().getFirst().sampledAt().isAfter(before.getFirst().metrics().getFirst().sampledAt()));
            assertTrue(scrapes.get() >= 2);
            await(() -> monitor.getSnapshots(SnapshotEvaluator.ALL).getLast().lastCheckedAt().isAfter(before.getLast().lastCheckedAt()));
            status.set(200);
            await(() -> monitor.getSnapshots(SnapshotEvaluator.ALL).getFirst().status() == ServiceStatus.GREEN);
            var recovered = monitor.getSnapshots(SnapshotEvaluator.ALL).getFirst();
            assertTrue(recovered.lastCheckedAt().isAfter(failed.lastCheckedAt()));
            assertNull(recovered.healthChecks().getFirst().error());
        } finally { monitor.stop(); server.stop(0); }
    }

    @Test void failuresStayLocalAndScopeReadsDoNotPoll() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new AtomicInteger();
        server.createContext("/", ex -> {
            calls.incrementAndGet();
            switch (ex.getRequestURI().getPath()) {
                case "/bad" -> reply(ex, 200, "{");
                case "/large" -> {
                    ex.sendResponseHeaders(200, 0); // chunked
                    try (var out = ex.getResponseBody()) {
                        out.write(" ".repeat(MonitoringService.MAX_BODY_BYTES).getBytes(StandardCharsets.UTF_8));
                        out.write("{\"status\":\"UP\"}".getBytes(StandardCharsets.UTF_8));
                    }
                }
                case "/missing" -> reply(ex, 404, "private response");
                case "/live" -> reply(ex, 200, "{\"status\":\"UP\"}");
                case "/metrics" -> reply(ex, 200, "bad NaN\nactive 1\n");
                default -> reply(ex, 500, "");
            }
        });
        server.start();
        var monitor = new MonitoringService();
        try {
            var base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            var target = new Service("target", "Target", base, 60, new Connection(5, true, Map.of()),
                    List.of(new Health(HealthType.READINESS, "/bad"), new Health(HealthType.READINESS, "/large"),
                            new Health(HealthType.READINESS, "/missing"), new Health(HealthType.LIVENESS, "/live")),
                    List.of(metric("bad", MetricType.COUNTER), metric("active", MetricType.GAUGE)));
            monitor.initialize(new MonitorConfig(List.of(target)));
            await(() -> monitor.getSnapshots(SnapshotEvaluator.ALL).getFirst().lastEvaluatedAt() != null);
            var all = monitor.getSnapshots(SnapshotEvaluator.ALL).getFirst();
            assertEquals(ServiceStatus.RED, all.status());
            assertEquals(ErrorType.INVALID_RESPONSE, all.healthChecks().get(0).error().type());
            assertEquals(ErrorType.INVALID_RESPONSE, all.healthChecks().get(1).error().type());
            assertEquals(200, all.healthChecks().get(1).httpStatus());
            assertEquals(ErrorType.HTTP_ERROR, all.healthChecks().get(2).error().type());
            assertEquals(404, all.healthChecks().get(2).httpStatus());
            assertFalse(all.toString().contains("private response"));
            assertEquals(HealthOutcome.UP, all.healthChecks().getLast().outcome());
            assertEquals(ErrorType.INVALID_RESPONSE, all.metrics().getFirst().error().type());
            assertEquals(MetricOutcome.OK, all.metrics().getLast().result());

            var live = monitor.getSnapshots(new Scope(HealthScope.LIVENESS, CriticalityScope.ALL)).getFirst();
            assertNull(live.status()); // included metric ERROR
            var healthy = monitor.getSnapshots(new Scope(HealthScope.LIVENESS, CriticalityScope.AMBER)).getFirst();
            assertEquals(ServiceStatus.GREEN, healthy.status());
            assertFalse(healthy.reason().contains("/bad"));
            assertEquals(4, healthy.healthChecks().size());
            assertEquals(2, healthy.metrics().size());
            assertFalse(healthy.healthChecks().getFirst().includedInScope());
            assertFalse(healthy.metrics().getFirst().includedInScope());
            assertEquals(all.metrics().getFirst().error(), healthy.metrics().getFirst().error());
            assertEquals(all.lastCheckedAt(), healthy.lastCheckedAt());
            assertEquals(all.lastEvaluatedAt(), healthy.lastEvaluatedAt());
            assertEquals(all, monitor.getSnapshots(SnapshotEvaluator.ALL).getFirst());
            assertEquals(5, calls.get());
        } finally { monitor.stop(); server.stop(0); }
    }

    @Test void refusedConnectionPublishesFailedAttempts() throws Exception {
        var monitor = new MonitoringService();
        // Reserve a loopback port without listening for TCP connections.
        try (var socket = new Socket()) {
            socket.bind(new InetSocketAddress("127.0.0.1", 0));
            var base = URI.create("http://127.0.0.1:" + socket.getLocalPort());
            var target = new Service("offline", "Offline", base, 60, new Connection(2, true, Map.of()),
                    List.of(new Health(HealthType.LIVENESS, "/live")), List.of(metric("active", MetricType.GAUGE)));
            monitor.initialize(new MonitorConfig(List.of(target)));
            await(() -> monitor.getSnapshots(SnapshotEvaluator.ALL).getFirst().lastCheckedAt() != null);
            var result = monitor.getSnapshots(SnapshotEvaluator.ALL).getFirst();
            assertEquals(ServiceStatus.RED, result.status());
            var health = result.healthChecks().getFirst();
            assertEquals(ErrorType.UNREACHABLE, health.error().type());
            assertNull(health.httpStatus());
            assertNotNull(health.checkedAt());
            assertTrue(health.durationMs() >= 0);
            var metric = result.metrics().getFirst();
            assertEquals(ErrorType.UNREACHABLE, metric.error().type());
            assertNull(metric.value());
            assertNotNull(metric.sampledAt());
        } finally { monitor.stop(); }
    }

    @Test void timeoutAfterHeadersPreservesStatusAndContinues() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var release = new CountDownLatch(1);
        var executor = Executors.newCachedThreadPool();
        server.setExecutor(executor);
        server.createContext("/stall", ex -> {
            ex.sendResponseHeaders(200, 0);
            ex.getResponseBody().flush();
            try { release.await(8, TimeUnit.SECONDS); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            finally { ex.close(); }
        });
        server.createContext("/down", ex -> reply(ex, 200, "{\"status\":\"DOWN\"}"));
        server.createContext("/metrics", ex -> reply(ex, 503, "active 1"));
        server.start();
        var monitor = new MonitoringService();
        try {
            var base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            var target = new Service("target", "Target", base, 60, new Connection(1, true, Map.of()),
                    List.of(new Health(HealthType.STARTUP, "/stall"), new Health(HealthType.READINESS, "/down")),
                    List.of(metric("active", MetricType.GAUGE)));
            monitor.initialize(new MonitorConfig(List.of(target)));
            await(() -> monitor.getSnapshots(SnapshotEvaluator.ALL).getFirst().lastCheckedAt() != null);
            var result = monitor.getSnapshots(SnapshotEvaluator.ALL).getFirst();
            var timedOut = result.healthChecks().getFirst();
            assertEquals(ErrorType.TIMEOUT, timedOut.error().type());
            assertEquals(200, timedOut.httpStatus());
            assertEquals(HealthOutcome.DOWN, result.healthChecks().getLast().outcome());
            assertEquals(ErrorType.HTTP_ERROR, result.metrics().getFirst().error().type());
            assertEquals(ServiceStatus.RED, result.status());
        } finally {
            release.countDown();
            monitor.stop();
            server.stop(0);
            executor.shutdownNow();
        }
    }

    private static Metric metric(String name, MetricType type) {
        return new Metric(name, name, "/metrics", type, null, CriticalityMetric.RED,
                List.of(new Threshold(ThresholdOperator.GTE, 2)));
    }

    private static Service service(String id, URI uri,long interval,Connection c,String endpoint) {
        return new Service(id,id,uri,interval,c,List.of(new Health(HealthType.LIVENESS,endpoint)),List.of());
    }
    private static void reply(com.sun.net.httpserver.HttpExchange ex,int code,String body) throws java.io.IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8); ex.sendResponseHeaders(code,bytes.length);
        try(var out=ex.getResponseBody()){out.write(bytes);} finally {ex.close();}
    }
    private static void await(java.util.function.BooleanSupplier ready) throws InterruptedException {
        long end = System.nanoTime()+Duration.ofSeconds(10).toNanos();
        while(!ready.getAsBoolean() && System.nanoTime()<end) Thread.sleep(20);
        assertTrue(ready.getAsBoolean(),"Polling did not finish in time");
    }
}

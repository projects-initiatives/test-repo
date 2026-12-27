# Monitoring (Developer 1)

Monitoring implements the existing `MonitoringDataProvider` and uses the shared model records. It does not expose a separate REST endpoint. Configuration and scope semantics follow `../contracts/configuration.md` and `../contracts/README.md`.

## Run (Windows PowerShell)

From the repository root:

```powershell
cd backend
$env:MONITOR_CONFIG_FILE = "../services.yaml"
mvn "-Dtest=ConfigLoaderTest,MonitoringLogicTest,PollingIntegrationTest" test
mvn quarkus:dev
```

The root `services.yaml` polls Flight, Weather and City every 3, 4 and 5 seconds respectively. All three expose health checks and Prometheus metrics. An unavailable target stays visible with errors. The monitor has its own readiness and liveness probes.

For regression tests, `services-ibm-test.yaml` preserves the IBM demo settings. The older `services-mocks.yaml` uses 10, 20 and 30 second intervals and watches metrics only on Flight. See the [Linux demo](#ibm-demo) for startup instructions.

## IBM Demo

This Linux demo uses [the original IBM mocks](https://github.com/projects-initiatives/health-monitoring-mock-services/tree/955f68c1bf726273026879d4d430fdaaaee0a35d)
with the root configuration. Use JDK 21, Maven 3.9
and Docker for PostgreSQL and Kafka Dev Services. Flight generates synthetic
data. Weather still contacts Open-Meteo.

Start each terminal in the Health Monitor root. Skip the clone if the mocks
are already checked out alongside this repository.

```bash
git clone git@github.com:projects-initiatives/health-monitoring-mock-services.git ../health-monitoring-mock-services
(cd ../health-monitoring-mock-services && mvn install -pl chaos-module -DskipTests)
```

Run each command in a separate terminal, waiting for each service to start
before the next one. Start City (8083), then Weather (8082), then Flight (8081).

```bash
(cd ../health-monitoring-mock-services/city-service && \
  mvn quarkus:dev -Ddebug=false -Dquarkus.http.host=127.0.0.1 \
    -Dchaos.schedule.enabled=false)
```

```bash
(cd ../health-monitoring-mock-services/weather-service && \
  mvn quarkus:dev -Ddebug=false -Dquarkus.http.host=127.0.0.1 \
    -Dchaos.schedule.enabled=false)
```

```bash
(cd ../health-monitoring-mock-services/flight-service && \
  mvn quarkus:dev -Ddebug=false -Dquarkus.http.host=127.0.0.1 \
    -Dchaos.schedule.enabled=false -Dflight.mock-data=true -Dflight.max-per-poll=1)
```

Return to [Quick Start](../README.md#quick-start) to build and run the monitor.
City may briefly report `METRIC_NOT_FOUND` until it exposes its first counter sample.
Wait for the next poll and click **Refresh now**.

### Test a fault

Open [the dashboard](http://127.0.0.1:8080/) with both filters at their defaults.
Run these commands one at a time. Wait at least three seconds after each change
and click **Refresh now**. With zero errors, one active fault triggers AMBER on Flight, two trigger
RED. The last command clears both faults.

```bash
curl -fsS -X POST 'http://127.0.0.1:8081/chaos/LATENCY?duration=180s&value=50'
curl -fsS -X POST 'http://127.0.0.1:8081/chaos/ERRORS?duration=180s&value=0.01'
curl -fsS -X POST http://127.0.0.1:8081/chaos/reset
```

## Implementation

- `ConfigLoader` validates the complete external YAML document and resolves required environment references before scheduling. Errors identify the field or structure and do not echo user input.
- `MonitorConfig` holds validated internal settings. Connection headers are excluded from its string representation.
- `MonitoringService` is a Quarkus application-scoped bean. Each service starts its first cycle immediately, followed by fixed-rate ticks at its configured interval. Cycles use Java 21 virtual threads; each service has at most one active cycle, and at most 16 HTTP requests are allowed at a time across the monitor. Health checks and distinct metrics endpoints are fetched sequentially within a service. Missed ticks during an active cycle are skipped rather than queued. Requests do not follow redirects. Metrics sharing a scrape endpoint use the same HTTP response in a cycle.
- The request deadline includes reading the body. Monitoring limits each health or metrics payload it parses to 4 MiB, including chunked responses. An oversized payload gives `INVALID_RESPONSE`. A status outside 100–599 also gives `INVALID_RESPONSE` with a null health HTTP code because there is no valid HTTP status to publish. The cycle continues with the remaining signals.
- Use HTTPS with `tlsVerify: true` (the default) for `authRef` and environment references in headers. Monitoring treats every such reference as potentially secret. HTTP and `tlsVerify: false` still work for targets without credentials, including the sample mocks. Literal headers must be nonsecret. The Java HTTP client reserves `Host`, `Connection`, `Content-Length`, `Expect` and `Upgrade`; these headers are rejected at startup with a safe diagnostic. `Authorization` is supplied only through `authRef`.
- Metrics requests default to `Accept: text/plain` to request Prometheus text from Quarkus. Health requests have no default `Accept` header. An explicit `connection.headers.Accept` (any casing) applies to both request types and replaces the metrics default. OpenMetrics exemplars are unsupported.
- `PrometheusSamples` matches the exact sample name and rejects missing, ambiguous, malformed or non-finite matching samples. It does not support PromQL or label selectors.
- `SnapshotEvaluator` evaluates all/all snapshots when cycles finish and projects stored snapshots for individual scopes without polling or changing timestamps. `null` represents pending, missing metric samples or empty scope, subject to red precedence.
- Quarkus SmallRye Health is already included in the repository POM. No target-dependent health bean is added, so monitored target failures do not set the monitor's own health status.

Configuration changes take effect after restart. Latest snapshots are stored in memory only. Logs contain IDs, aggregate statuses and error categories, not request headers, response bodies or exception details.

## MVP limitations

- Restarting clears snapshots. There is no history or live configuration reload.
- Counter and Gauge thresholds use absolute values from a single finite sample
  per exact name. Rates, label selection and aggregation are unsupported.
- Missing samples, pending results or an empty selection can give an undetermined
  status (`null`). A selected red condition takes precedence.
- Log-pattern monitoring (CFG-08) is outside the MVP.

## Tests

`MonitoringLogicTest` covers threshold operators, status priority, scope projection, sample parsing and immutable results. `ConfigLoaderTest` covers the checked-in sample, defaults, malformed configuration and secret resolution. `PollingIntegrationTest` uses local HTTP endpoints and checks independent intervals, timeout before and after headers, connection refusal, malformed and oversized responses, HTTP errors, status recovery and scope reads without polling.

Run `mvn clean verify` from `backend/` without setting `MONITOR_CONFIG_FILE`. The REST stub profile disables application lifecycle observers for that profile only. The real-provider test starts its own loopback targets and writes an isolated YAML file under `target/` before Quarkus starts.

# Monitoring (Developer 1)

Monitoring implements the existing `MonitoringDataProvider` and uses the shared model records. It does not expose a separate REST endpoint. Configuration and scope semantics follow `../contracts/configuration.md` and `../contracts/README.md`.

## Run (Windows PowerShell)

From the repository root:

```powershell
cd backend
$env:MONITOR_CONFIG_FILE = "../services.yaml"
mvn test
mvn quarkus:dev
```

The existing `services.yaml` is unchanged. For a local three-target example use `$env:MONITOR_CONFIG_FILE = "../services-mocks.yaml"` before starting Quarkus. It polls flight (8081) every 10 seconds, weather (8082) every 20 seconds and city (8083) every 30 seconds. The latter two entries use health checks only; flight also has the two watched metrics from the shared example. Intervals are illustrative operator choices. A target that is not running is reported as failed without preventing the monitor from starting. Quarkus' own `/q/health/live` and `/q/health/ready` belong to the monitor, not its targets. The mock repository requires Docker or Podman for its Kafka and PostgreSQL Dev Services; see its README and `run-all.sh` for instructions. Use separate terminals/processes for the mock services and the monitor.

## Implementation

- `ConfigLoader` validates the complete external YAML document and resolves required environment references before scheduling. Errors identify the field or structure and do not echo user input.
- `MonitorConfig` holds validated internal settings. Connection headers are excluded from its string representation.
- `MonitoringService` is a Quarkus application-scoped bean. Each service starts its first cycle immediately, followed by fixed-rate ticks at its configured interval. Cycles use Java 21 virtual threads; each service has at most one active cycle, and at most 16 HTTP requests are allowed at a time across the monitor. Health checks and distinct metrics endpoints are fetched sequentially within a service. Missed ticks during an active cycle are skipped rather than queued. Requests do not follow redirects. Metrics sharing a scrape endpoint use the same HTTP response in a cycle.
- The HTTP request deadline includes receiving the body. `tlsVerify: false` opts into an insecure TLS client (certificate and hostname verification disabled); leave verification enabled for real services and secrets. The Java HTTP client reserves `Host`, `Connection`, `Content-Length`, `Expect` and `Upgrade`; these headers are rejected at startup with a safe diagnostic. `Authorization` is supplied only through `authRef`.
- `PrometheusSamples` matches the exact sample name and rejects missing, ambiguous, malformed or non-finite matching samples. It does not support PromQL or label selectors.
- `SnapshotEvaluator` evaluates all/all snapshots when cycles finish and projects stored snapshots for individual scopes without polling or changing timestamps. `null` represents pending, missing metric samples or empty scope, subject to red precedence.
- Quarkus SmallRye Health is already included in the repository POM. No target-dependent health bean is added, so monitored target failures do not set the monitor's own health status.

Configuration changes take effect after restart. Latest snapshots are stored in memory only. Logs contain IDs, aggregate statuses and error categories, not request headers, response bodies or exception details.

## Tests

`MonitoringLogicTest` covers threshold operators, status priority, scope projection, sample parsing and immutable results. `ConfigLoaderTest` covers the checked-in sample, defaults, malformed configuration and secret resolution. `PollingIntegrationTest` uses local HTTP endpoints and checks independent intervals, timeout, 503 DOWN and contradictory health status. `mvn test` is required with real Maven dependencies before merge.

# Health Monitoring Platform contracts

[OpenAPI](openapi.yaml) is authoritative for the Lit client. [Configuration](configuration.md)
defines the operator input. The Java sources under `backend/src/main/java/org/healthmonitor`
define the in-process boundary.

Monitoring and REST run in one Quarkus application. In production, Quarkus injects
`MonitoringService` as the `MonitoringDataProvider` for `GET /api/v1/services`.
The endpoint reads the latest in-memory snapshots without triggering a poll.
Packaging the static Lit build in the same image is a separate delivery requirement (ARCH-02).

## Developer 1 — Monitoring

At Quarkus startup, `monitoring.MonitoringService` validates the YAML, initializes
all configured results as PENDING and schedules polling independently of REST requests.
It implements
[`model.contract.MonitoringDataProvider`](../backend/src/main/java/org/healthmonitor/model/contract/MonitoringDataProvider.java)
with the following method.

```java
List<ServiceSnapshot> getSnapshots(Scope scope);
```

The caller supplies a non-null scope with both filters. Return an immutable list of
all services with every check and metric, including excluded signals. Use the records
in `model` and enums in `model.enums`. Publish a complete immutable snapshot per
service after a cycle. Concurrent reads can see different cycle times across services.
Keep only the latest data. Never modify a published list or record. No global current
filter exists. A read projects the latest results into the requested scope without
polling, updating timestamps or changing the stored all/all evaluation.

Monitoring owns polling, parsing, individual results and **all** evaluation.
Choose scheduling, HTTP client, storage and worker limits internally. Isolate target
failures, bound concurrency and enforce timeouts. Log safe polling, configuration and
evaluation diagnostics. The monitor's own health is independent of targets (OPS-01–05).

### Signal and error rules (EVAL-01, EVAL-08)

- Health endpoints return a JSON object with a top-level status. A valid 200 UP is UP.
  A valid DOWN with 200 or 503 is DOWN. Preserve the HTTP code. Other valid HTTP statuses
  yield ERROR with HTTP_ERROR. Malformed or contradictory 200/503 health responses
  yield ERROR with INVALID_RESPONSE. A 503 carrying a valid DOWN is a confirmed failure.
- Metrics require HTTP 200 and a finite matching sample as specified in
  [configuration.md](configuration.md). Other HTTP codes give HTTP_ERROR.
  Any matched threshold yields the configured AMBER or RED result, otherwise OK.
  Preserve the metric result even when excluded.
- For either kind of signal, timeout gives TIMEOUT and connection failure gives
  UNREACHABLE. Only ERROR has a CheckError with a category and safe message.
  METRIC_NOT_FOUND and AMBIGUOUS_METRIC apply only to metrics. Keep the target path
  on the result. Never leak credentials, references or exception details.
- Before a first attempt, PENDING has null time, duration, HTTP code and error where
  applicable. Metric value is null for PENDING and ERROR. A completed attempt always
  has a timestamp and nonnegative duration, including failure. Zero is a real duration.
  `httpStatus` is null when no valid HTTP status code (100–599) is available.
  For example, a code of 600 yields ERROR with INVALID_RESPONSE and a null
  `httpStatus`. A timeout after valid response headers preserves the received code.

### Scope and priority (EVAL-02–07, EVAL-09)

HealthType matches only the health filter. CriticalityMetric matches only the metric
filter. ALL matches every signal of its group. Set each includedInScope accordingly.
Use just the included signals for status and reason. Apply the first matching row.

| Condition | Status |
| --- | --- |
| Any health DOWN or ERROR, or any metric RED, even with missing data | RED |
| No included signals | null |
| Any PENDING or metric ERROR, even with an AMBER breach | null |
| Any metric AMBER | AMBER |
| All remaining signals healthy | GREEN |

Either group alone suffices. For example, a selected red metric breach with no
selected checks gives RED. An excluded timeout has no effect on a healthy selection.
The null cases are MVP decisions. Always supply one safe sentence explaining the
selected result. Name contributing failed endpoints and breached red metrics, identify
amber contributors for AMBER and distinguish waiting, missing samples and empty scope
for null. Never count excluded failures in the explanation.

## Developer 2 — REST

`api.resources.HealthMonitorResource` serves `GET /api/v1/services`. It validates
decoded query keys and values before constructing `Scope`. Values must be lowercase
and match exactly, without trimming.
Each absent parameter independently defaults to `all`. Reject unknown keys, repeated
keys, empty or unsupported values with HTTP 400 and `api.ApiError(message)`.

| Query key | Values in order | Java constants in the same order |
| --- | --- | --- |
| healthType | all, startup, readiness, liveness | HealthScope.ALL, STARTUP, READINESS, LIVENESS |
| criticality | all, amber, red | CriticalityScope.ALL, AMBER, RED |

For each valid request, the resource calls `provider.getSnapshots(scope)` once
and returns HTTP 200 with an `api.ServicesResponse`. Failed targets remain in
`services`. With zero configured services, the array is empty. Unexpected provider
failures return HTTP 500 with a safe `ApiError`.

Only the isolated REST tests use `StubProvider` with the contract examples.
Integration tests run the real `MonitoringService`.

### Field sources and wire format

| JSON | Source |
| --- | --- |
| scope, services | Effective request Scope and the entire provider result |
| Service id, name, baseUrl, intervalSeconds | Validated service identity, resolved origin and effective whole-second interval |
| healthChecks, metrics | All configured signals with their latest attempt data |
| type, endpoint, metric id/name/unit/criticality/thresholds | Configuration, with enum names normalized to uppercase and unit null when absent |
| outcome, httpStatus, checkedAt, durationMs, error | Latest health attempt |
| result, value, sampledAt, durationMs, error | Latest metric attempt and threshold comparison |
| lastCheckedAt, lastEvaluatedAt | Completion of the latest polling cycle and scheduled evaluation respectively, null until each occurs |
| status, reason, includedInScope | Monitoring's projection for the supplied scope |
| ApiError.message | Safe REST request or internal error diagnostic |

All response keys are required, including explicit nulls. Use UTC ISO 8601 strings
ending in Z for Instant and milliseconds for durations. Jackson maps CheckError.type
to category, MetricResult.criticalityMetric to criticality, scope enums to lowercase,
and GT/GTE/LT/LTE to `>`, `>=`, `<`, `<=`. Other enums use Java names.
REST passes the shared records through without reading configuration or storage.

## Developer 3 — Lit (UX-01–07)

Start with both filters at all. Show every service with its name, accessible indicator,
status text, reason and last check time. Preserve selection by service ID. Show details
below the list (below the selected row on narrow screens), including the origin,
interval, evaluation time, checks, diagnostics, metrics, units, thresholds and sample times.
Show the effective scope and label excluded signals. Render null status as undetermined
with the supplied reason. Never infer status from values or parse reason as a code.

Fetch on filter change, manual refresh and every 30 seconds (MVP UI cadence independent
of polling). Keep the selected filters. Show the client time of the last successful GET.
Refresh never forces a poll. Component design and request scheduling are frontend choices.

Synthetic fixtures can be served locally without a running backend.

| File | Scenario |
| --- | --- |
| [services.json](examples/services.json) | Default AMBER, plus a RED timeout |
| [services-filtered.json](examples/services-filtered.json) | Same data with criticality=red, AMBER becomes GREEN |
| [services-incomplete.json](examples/services-incomplete.json) | Missing sample with an amber breach, plus pending checks and metrics |
| [empty.json](examples/empty.json) | No configured services |

The flight entry follows the root YAML. Additional targets are synthetic. These are
independent fixtures, not a chronological sequence.

## Integration

From `backend/` with Java 21, run `mvn clean verify`. Tests need no operator
configuration. To start Quarkus in dev mode from that directory, set
`MONITOR_CONFIG_FILE=../services.yaml` and run `mvn quarkus:dev`.
See the [Backend guide](../backend/README_BACK.md) for request examples and the
[Monitoring guide](../backend/MONITORING.md) for PowerShell instructions.

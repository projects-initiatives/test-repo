# Health Monitoring Platform contracts

[OpenAPI](openapi.yaml) is authoritative for the Lit client. [Configuration](configuration.md)
defines the operator input. The Java sources under `backend/src/main/java/org/healthmonitor`
define the in-process boundary. This contract describes the target behavior. The current
MonitoringService is a scaffold and the services endpoint is not yet implemented.

One Quarkus application hosts Monitoring, REST and the static Lit build in one image
(ARCH-01–05). No internal HTTP calls or historical database are needed.

## Developer 1 — Monitoring

Start with Quarkus, validate YAML, initialize all configured results as PENDING and
schedule polling independently of REST requests. Implement
[`model.contract.MonitoringDataProvider`](../backend/src/main/java/org/healthmonitor/model/contract/MonitoringDataProvider.java)
in `monitoring.MonitoringService`.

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
  A valid DOWN with 200 or 503 is DOWN. Preserve the HTTP code. Other HTTP statuses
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
  A health HTTP code is null if no response was received.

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

Implement `GET /api/v1/services` in `api.resources`. Validate decoded query keys and
values before constructing Scope. Require exact lowercase values without trimming.
Each absent parameter independently defaults to `all`. Reject unknown keys, repeated
keys, empty or unsupported values with HTTP 400 and `api.ApiError(message)`.

| Query key | Values in order | Java constants in the same order |
| --- | --- | --- |
| healthType | all, startup, readiness, liveness | HealthScope.ALL, STARTUP, READINESS, LIVENESS |
| criticality | all, amber, red | CriticalityScope.ALL, AMBER, RED |

Call the provider once. Return HTTP 200 and
`new ServicesResponse(scope, provider.getSnapshots(scope))` from package `api`.
Include failed targets and return an empty services array for zero configured services.
Unexpected internal failures give HTTP 500 and a safe ApiError. The REST developer
chooses parameter binding and exception handling. Query decoding is separate from Jackson.
Use a provider stub with the examples for independent development.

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

Run `mvn test` with Java 21 from `backend/`. Review contract, fixture and model changes
together. Integrate shared changes from `feat/backend` into `main` for all three developers.

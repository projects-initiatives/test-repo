# Monitoring configuration for the MVP

This is the input contract for ARCH-04 and CFG-01–07. [services.yaml](../services.yaml)
configures Flight (8081), Weather (8082) and City (8083). The loader belongs to Monitoring.

## File selection and validation

At Quarkus startup, read one UTF-8 YAML document from the path in
`MONITOR_CONFIG_FILE`, defaulting to `services.yaml` in the process working directory.
Relative paths resolve against that directory. For a process started in `backend/`,
set `MONITOR_CONFIG_FILE=../services.yaml`. A deployment can point to a mounted file.
Changes take effect on restart. There is no implicit merge with Quarkus application config.

Validate the entire document and resolve required secret references before scheduling
any polling. Fail application startup on missing or unreadable files, empty documents,
invalid YAML, duplicate keys, unknown fields, wrong types, explicit nulls, invalid values
or missing secrets. Report the field path and the violated rule without echoing sensitive
input. Target availability is checked by polling, never by configuration validation.

The root is a mapping with one required mapping named `monitor`. A valid empty deployment is

```yaml
monitor:
  services: []
```

All names and enum values are case-sensitive. Strings must be nonblank. IDs are strings
matching `^[A-Za-z0-9._-]+$`. Durations are positive whole seconds written as strings
such as `10s` (digits followed by lowercase `s`, fitting a Java duration in seconds).
Defaults apply only to omitted fields.

## Docker

The image copies the root `services.yaml` to `/config/services.yaml` at build time.
Rebuild after changing the bundled file. Keep private YAML outside the build context.
To replace the bundled configuration at runtime on Linux, mount a file readable
by UID 10001. On Fedora, `:ro,Z` gives the file a private SELinux label.

```bash
docker run --rm --network host -v "$PWD/services.yaml:/config/services.yaml:ro,Z" health-monitor
```

Recreate the container after editing a mounted file. For another mount destination,
set `MONITOR_CONFIG_FILE` to the corresponding container path. Invalid files still
prevent startup. The image binds Quarkus to loopback. For bridge networking,
use targets reachable from the container and publish the dashboard locally:

```bash
docker run --rm -p 127.0.0.1:8080:8080 -e QUARKUS_HTTP_HOST=0.0.0.0 health-monitor
```

## Services and checks

| Field | Type and constraints | Presence or default |
| --- | --- | --- |
| monitor.defaultInterval | Duration for both checks and metrics | `30s` |
| monitor.services | List of 0..N service mappings | Required |
| service.id | Stable ID unique across services | Required |
| service.name | Display string | Required |
| service.baseUrl | HTTP(S) origin or bare host (defaults to HTTP) | Required |
| service.port | Integer 1–65535 | Origin port or scheme default |
| service.interval | Duration overriding both polling intervals | monitor.defaultInterval |
| service.connection | Connection mapping below | Default settings |
| service.healthEndpoints | Nonempty list of endpoint mappings | Required |
| endpoint.type | `startup`, `readiness` or `liveness` | Required |
| endpoint.path | Absolute path on the service | Required |
| service.metrics | List of watched metric mappings | Empty list |

Require a valid host. Reject user information, query, fragment and non-root paths in
the origin. Reject two explicit ports and out-of-range ports. Combine the scheme, host
and explicit port once for the public base URL. Endpoint and metric paths start with
one slash and contain no authority, query, fragment or dot segments. Use the exact
configured path in results. The pair (type, path) must be unique within a service.
Several paths of the same type are valid. Keep IDs stable across edits and restarts.

## Connection settings

These settings apply to every health and metrics request for the service.

| Field | Type and constraints | Default |
| --- | --- | --- |
| timeout | Per-request duration, including reading the body | `5s` |
| tlsVerify | Boolean controlling certificate and hostname verification for HTTPS | `true` |
| headers | Mapping of HTTP header names to nonsecret strings or environment references | Empty mapping |
| authRef | Environment reference to a bearer token | No authentication |

Header names must be valid HTTP tokens and unique regardless of case. The loader
rejects `Host`, `Connection`, `Content-Length`, `Expect` and `Upgrade` because the
Java HTTP client manages them. Use `authRef` for `Authorization: Bearer <token>`.
Setting `Authorization` directly in `headers` fails startup validation.
Header values must be nonblank, contain no CR or LF after resolution and pass
the Java HTTP client's header validation.

Use literal values only for nonsecret headers. An environment reference must
occupy the entire value (`${NAME}`), where NAME matches `[A-Za-z_][A-Za-z0-9_]*`
and the environment variable has a nonblank value. Monitoring resolves references
only in `authRef` and `headers`. Both `authRef` and **any** header reference require
an HTTPS origin with `tlsVerify: true` (the default). Otherwise startup fails.
Never commit credentials or expose references, resolved values, headers or raw
response bodies in public fields or diagnostics.

Metrics requests default to `Accept: text/plain` for Prometheus text. Health
requests have no default `Accept` header. An explicit `Accept` in `headers`
(any casing) applies to both request types and replaces the metrics default
without adding a duplicate. The parser does not support OpenMetrics exemplars.

```yaml
connection:
  timeout: 5s
  tlsVerify: true
  headers:
    X-Client: health-monitor
    X-Api-Key: "${MONITOR_API_KEY}"
  authRef: "${MONITOR_TOKEN}"
```

## Watched metrics

| Field | Type and constraints | Presence or default |
| --- | --- | --- |
| id | Stable ID unique within this service | Required |
| name | Exact Prometheus sample name, including any suffix | Required |
| endpoint | Absolute path, for example `/q/metrics` | Required |
| type | `Counter` or `Gauge` | Required |
| unit | Display string for the sample and thresholds | Absent becomes JSON null |
| criticality | `amber` or `red` | Required |
| thresholds | Nonempty list of mappings, all using this criticality | Required |
| threshold.operator | Quoted string `>`, `>=`, `<` or `<=` | Required |
| threshold.value | Finite number representable as a Java double | Required |

Read Prometheus text as exposed by the mocks. Match sample names exactly, ignoring
comments and metadata. One matching series supplies its finite value. Zero matches
gives METRIC_NOT_FOUND. Multiple matches, including different label sets, give
AMBIGUOUS_METRIC. Never select the first series arbitrarily. Malformed samples and
non-finite values give INVALID_RESPONSE. These are polling results, not startup errors.

Compare the latest absolute Counter or Gauge sample directly to each threshold in the
same unit. A Counter reset simply lowers the next value. No delta, time window, rate,
PromQL, label selector or aggregation is supported. A single matching threshold suffices.
For two criticalities on the same sample use two entries with distinct IDs.
Use the plural `thresholds` even for one limit. Reject `threshold` and `window`.

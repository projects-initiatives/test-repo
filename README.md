# Health Monitoring Platform

[Build and run](#docker-build-and-run) · [IBM demo](#running-with-ibm-mock-services) · [REST API](#rest-api) · [Development](#local-development) · [Testing](#testing) · [Troubleshooting](#troubleshooting)

## Project overview

Health Monitor gives operators one view of the services listed in an external YAML file.
It polls startup, readiness and liveness endpoints, reads Prometheus Counter and Gauge
samples and compares them with configured thresholds. Select a service to see which
check or metric explains its status, along with timestamps, durations and diagnostics.

The dashboard starts with **All checks** and **All status criticalities**. Filters change
which signals count toward each status. Every service stays visible. Changing a filter
or clicking **Refresh now** fetches the latest results. The dashboard also refreshes
30 seconds after each request finishes, independently of the polling intervals.

| Status | First matching rule for the selected signals |
| --- | --- |
| RED | A check is DOWN or ERROR, or a red threshold is met. |
| UNDETERMINED | No signals are selected, a result is pending or a metric sample is unavailable. The API returns `null`. |
| AMBER | An amber threshold is met. |
| GREEN | All selected checks are UP and no selected metric breaches a threshold. |

## Architecture

```mermaid
flowchart LR
    B[Browser] --> UI[Lit frontend]
    subgraph container["One Docker container · Quarkus"]
        Assets[Static assets]
        API[REST API] --> P[MonitoringDataProvider] --> M[Monitoring and evaluation]
    end
    Assets -. served to .-> UI
    UI -->|GET snapshots| API
    M -->|Scheduled HTTP polls| S[External services]
```

Quarkus serves the compiled UI and REST API on the same port. Lit runs in the browser
and displays the status and reason calculated on the server. Production needs no Node.js
server. Inside Quarkus, `MonitoringService` implements `MonitoringDataProvider`.
It starts polling at application startup and keeps the latest complete snapshot per
service in memory, even with no browser connected. A request evaluates the selected
scope against those snapshots. Kafka and PostgreSQL belong to the external IBM demo.

## Technology stack

| Layer | Technologies |
| --- | --- |
| Backend | Java 21, Quarkus 4.0.1, Quarkus REST with Jackson, SmallRye Health and OpenAPI, SnakeYAML |
| Browser | Lit 3.3.3, TypeScript 7.0.2, Vite 8.4.2 |
| Tests | Quarkus JUnit, REST Assured, Vitest 5.1.2, happy-dom 21.0.4 |
| Build and runtime | Node.js 22 with npm, Maven 3.9, Docker BuildKit, Eclipse Temurin 21 JRE |

Versions come from the [POM](backend/pom.xml), [npm lockfile](frontend/package-lock.json)
and [Dockerfile](backend/src/main/docker/Dockerfile.jvm).

## Repository structure

```text
backend/
  src/main/java/org/healthmonitor/
    api/            REST resource and responses
    model/          Shared records and provider interface
    monitoring/     YAML validation, polling, sampling and evaluation
  src/main/docker/Dockerfile.jvm   Combined production build
frontend/               Lit client, Vite configuration and tests
contracts/              YAML specification, OpenAPI and JSON examples
services.yaml           Single Flight target
services-mocks.yaml     Three targets, metrics on Flight only
services-ibm-test.yaml  Three targets with demo thresholds
.dockerignore           Files allowed in the build context
.github/workflows/      GitHub Actions verification and image build
```

## Prerequisites

These instructions use Bash on Linux. Cloning requires Git and GitHub SSH access
to the respective repositories. After cloning, run commands from the Health Monitor root.

- **Docker build and run** require a running Docker daemon with BuildKit, access to
  base images and dependency registries, and a free host port (8080 below). Java,
  Maven and Node.js are supplied by the build stages. Use a browser and curl for checks.
- **Local development without Docker** uses JDK 21, Maven 3.9 and Node.js 22.12+
  with npm. Set `JAVA_HOME` to the JDK and check `mvn -v`.
- **IBM demo** also needs a local JDK 21 and Maven, Docker accessible to Quarkus
  Dev Services, ports 8081–8083 and network access to Open-Meteo. Allow time for
  the first container image and dependency downloads.

## Docker build and run

### Clone the repository

```bash
git clone git@github.com:projects-initiatives/test-repo.git
cd test-repo
```

### Build the Docker image

```bash
docker build \
  -f backend/src/main/docker/Dockerfile.jvm \
  -t health-monitor:latest .
```

`docker build` creates the image. `-f` selects the JVM Dockerfile and `-t` sets the
local name and tag. The final `.` supplies the **repository root** as context.
Building from `backend/` would leave `frontend/` and `contracts/` outside the context.
[.dockerignore](.dockerignore) excludes host build outputs and operator YAML files.

1. **Frontend** runs `npm ci` with the lockfile, then `npm run build` runs TypeScript
   checking and Vite to produce `dist/`.
2. **Backend** copies that output into `src/main/resources/META-INF/resources/`.
   Maven packages Quarkus and the shared OpenAPI file with tests skipped.
3. **Runtime** copies the entire `target/quarkus-app/` distribution into `/app`
   and runs `java -jar quarkus-run.jar` as UID/GID `10001:10001`.

No separate frontend or backend build is needed.

### Configure monitored services

For a first run, create a dedicated temporary directory and a minimal one-service
configuration. This example checks the monitor's own readiness inside the container.
Keep the same shell for the run command.

```bash
config_dir=$(mktemp -d)
chmod 755 "$config_dir"
cat > "$config_dir/services.yaml" <<'YAML'
monitor:
  services:
    - id: monitor
      name: Health Monitor
      baseUrl: http://127.0.0.1
      port: 8080
      healthEndpoints:
        - {type: readiness, path: /q/health/ready}
YAML
chmod 644 "$config_dir/services.yaml"
```

An empty dashboard needs only this YAML.

```yaml
monitor:
  services: []
```

For real targets, edit `$config_dir/services.yaml`. [services.yaml](services.yaml) shows Flight
with three probes and two metrics. [services-ibm-test.yaml](services-ibm-test.yaml)
configures the [IBM demo](#running-with-ibm-mock-services). See the
[configuration contract](contracts/configuration.md) for all fields and validation rules.

- Give each service a unique stable `id`, display `name`, HTTP(S) origin or host
  `baseUrl` and optional `port` specified only once. Supply at least one
  `healthEndpoints` entry with a `type` and absolute `path`.
- `interval` overrides `monitor.defaultInterval` (default `30s`) for checks and metrics.
  `connection.timeout` limits each request including the body (default `5s`).
  Use positive whole seconds with an `s` suffix.
- Each optional `metrics` entry needs a service-local unique `id`, exact sample
  `name`, `endpoint`, `type` (`Counter` or `Gauge`), `criticality` (`amber` or `red`)
  and a nonempty `thresholds` list, e.g. `[{operator: ">=", value: 1}]`. Allowed
  operators are `>`, `>=`, `<` and `<=`. The display `unit` is optional.
- Use `connection.headers` for nonsecret headers or whole-value environment references.
  For bearer authentication use `connection.authRef` with a value such as `"${MONITOR_TOKEN}"`.
  Pass an already exported variable with `-e MONITOR_TOKEN` before the image name.
  All references require HTTPS and `tlsVerify: true` (default). Keep secrets out of
  YAML, Git and image layers. Keep private configuration outside the build context.

### Run the Docker container

```bash
docker run -d --name health-monitor \
  -p 127.0.0.1:8080:8080 \
  -v "$config_dir:/config:ro" \
  -e MONITOR_CONFIG_FILE=/config/services.yaml \
  health-monitor:latest
```

`docker run -d` starts a detached container named `health-monitor`. The port mapping
publishes container port 8080 on the host's loopback port 8080. The bind mount
makes the directory available read-only at `/config`. `MONITOR_CONFIG_FILE` selects
the file **inside** the container and defaults to the path shown. Relative paths
resolve from `/app`. A missing, unreadable or invalid file prevents startup.
The non-root process must be able to traverse the mounted directory and read the file.
Use these permissions only for public samples. For private files grant access
specifically to the runtime user or group.

**Fedora / SELinux** — If enforcing policy denies access, replace `:ro` with
`:ro,Z` on a dedicated private configuration directory. Docker may relabel its
contents. Avoid relabeling the repository or a shared directory.

### Docker networking

- A browser on the host uses `127.0.0.1:8080` to reach the published port.
  In the default bridge network, `localhost` in YAML refers to the monitor container
  itself. The first example works for this reason. Flight on the host would be unreachable.
- For an external HTTP service, use a hostname and port reachable **from the container**.
  For containers on the same user-defined Docker network, join that network with
  `--network` and use the target's Docker DNS name and internal port.
- On Linux, `--network host` shares the host network namespace. The
  [IBM example](#running-with-ibm-mock-services) uses it to reach host loopback
  and binds Quarkus to loopback. Omit `-p` in this mode.

### Open the application

After Quarkus starts, open the [dashboard](http://127.0.0.1:8080/) in a browser.
The first self-check can show RED with `UNREACHABLE` because polling starts before
the HTTP listener is ready. Wait 30 seconds and click **Refresh now**. The next
successful readiness check turns the row GREEN.

| Resource | URL |
| --- | --- |
| Dashboard | <http://127.0.0.1:8080/> |
| REST snapshots | <http://127.0.0.1:8080/api/v1/services> |
| OpenAPI document | <http://127.0.0.1:8080/q/openapi> |
| Monitor liveness | <http://127.0.0.1:8080/q/health/live> |
| Monitor readiness | <http://127.0.0.1:8080/q/health/ready> |

The monitor's own probes can stay UP while a target is RED.

### Stop, restart and rebuild

```bash
docker ps
docker logs --tail 50 health-monitor
docker stop health-monitor
docker start health-monitor
```

After editing the mounted YAML, run `docker restart health-monitor` to reload it.
No rebuild is needed. To change the mount, environment or network, stop and remove
the container with the commands below, then repeat the appropriate run command.
After a code change, also repeat the [image build](#build-the-docker-image) before running it.

```bash
docker stop health-monitor
docker rm health-monitor
```

## Running with IBM mock-services

This Linux demo uses the [original IBM mocks](https://github.com/projects-initiatives/health-monitoring-mock-services/tree/955f68c1bf726273026879d4d430fdaaaee0a35d).
First [clone Health Monitor](#clone-the-repository) if needed. Start in its root in
**each** terminal. [Stop and remove](#stop-restart-and-rebuild) any earlier
`health-monitor` container before reusing its name and port.

| Component | Port | Role |
| --- | --- | --- |
| Health Monitor | 8080 | Dashboard, REST API and monitor probes |
| Flight | 8081 | Publishes flights to Kafka |
| Weather | 8082 | Consumes flights, calls Open-Meteo and forwards records to City |
| City | 8083 | Enriches records and stores them in PostgreSQL |
| Chaos Module | Each mock's HTTP port | Shared library exposing `/chaos` and health checks |
| Kafka / PostgreSQL | 9092 / 5432 inside Docker, dynamic host ports | Managed by Quarkus Dev Services |
| Vite | 5173 | Local frontend development only |

**1–2. Clone the mocks alongside this checkout and install the shared module.**
Skip the clone if that sibling directory is already present. Repeat the install
after changes to the module.

```bash
git clone git@github.com:projects-initiatives/health-monitoring-mock-services.git ../health-monitoring-mock-services
(cd ../health-monitoring-mock-services && mvn install -pl chaos-module -DskipTests)
```

**3. Start City** in terminal 1. Wait for Quarkus to start and PostgreSQL to initialize.

```bash
(cd ../health-monitoring-mock-services/city-service && \
  mvn quarkus:dev -Ddebug=false -Dquarkus.http.host=127.0.0.1 \
    -Dchaos.schedule.enabled=false)
```

**4. Start Weather** in terminal 2. Wait for Kafka and Weather to start before Flight.

```bash
(cd ../health-monitoring-mock-services/weather-service && \
  mvn quarkus:dev -Ddebug=false -Dquarkus.http.host=127.0.0.1 \
    -Dchaos.schedule.enabled=false)
```

**5. Start Flight** in terminal 3. This generates one synthetic flight per poll,
avoiding OpenSky rate limits. Weather still contacts Open-Meteo. The commands disable
debug ports and scheduled faults while keeping the manual Chaos API enabled.

```bash
(cd ../health-monitoring-mock-services/flight-service && \
  mvn quarkus:dev -Ddebug=false -Dquarkus.http.host=127.0.0.1 \
    -Dchaos.schedule.enabled=false -Dflight.mock-data=true -Dflight.max-per-poll=1)
```

**6. Check readiness** in terminal 4. Expect HTTP 200 and top-level `UP` from all
three. If a probe fails, check the corresponding Maven log and retry after startup.

```bash
for port in 8083 8082 8081; do
  curl -sS -w "\n$port HTTP %{http_code}\n" "http://127.0.0.1:$port/q/health/ready"
done
```

**7. Build Health Monitor** using the [Docker build command](#build-the-docker-image)
from the Health Monitor root. Reuse the image if already built from this checkout.

**8. Run with the IBM configuration** in terminal 4. The three loopback targets
are polled every 3 s (Flight), 4 s (Weather) and 5 s (City).

```bash
config_dir=$(mktemp -d)
chmod 755 "$config_dir"
install -m 644 services-ibm-test.yaml "$config_dir/services-ibm-test.yaml"
docker run -d --name health-monitor --network host \
  -e QUARKUS_HTTP_HOST=127.0.0.1 \
  -v "$config_dir:/config:ro" \
  -e MONITOR_CONFIG_FILE=/config/services-ibm-test.yaml \
  health-monitor:latest
```

**9. Open the [dashboard](http://127.0.0.1:8080/)** and select **Flight Service**.
Expect three service rows. City may briefly show UNDETERMINED until the first
enrichment registers `city_records_failed_total`.

### Demonstration scenarios

Use terminal 4 and keep both filters at their defaults initially. After each change,
wait for the next Flight poll (about 3 seconds), then click **Refresh now** or wait
for automatic refresh. The two gauge entries both read `chaos_active_faults`.

**GREEN** — Start with no active faults. Expect three UP probes, a zero gauge and
zero Flight API errors on a healthy new instance.

```bash
flight=http://127.0.0.1:8081
curl -fsS -X POST "$flight/chaos/reset"
curl -fsS "$flight/chaos"
```

**AMBER** — Add 50 ms of latency. The gauge reaches the amber threshold of 1.
The probes stay UP because the latency applies to business endpoints.

```bash
curl -fsS -X POST "$flight/chaos/LATENCY?duration=180s&value=50"
```

**RED** — Add a 1% error rate before the first fault expires. Both thresholds now match.
The red threshold of 2 takes precedence. Check the reason and the two gauge rows.

```bash
curl -fsS -X POST "$flight/chaos/ERRORS?duration=180s&value=0.01"
```

**Readiness DOWN** — Clear both faults, then fail only readiness for 60 seconds.
Expect HTTP 503 with `DOWN` and a RED Flight row naming `/q/health/ready`.

```bash
curl -fsS -X POST "$flight/chaos/reset"
curl -fsS -X POST "$flight/chaos/READINESS_DOWN?duration=60s"
curl -i "$flight/q/health/ready"
```

**Filtering** — While readiness is DOWN, try these selections. Excluded checks and
metrics remain visible in the details.

| Health check type | Metric criticality | Flight status and reason |
| --- | --- | --- |
| Readiness | Red | RED from the failed probe |
| Startup | All status criticalities | AMBER from one active fault |
| Startup | Red | GREEN because startup is UP and the red threshold is 2 |

**Automatic recovery** — Restore both default filters. Let the fault expire and
wait for a poll and an automatic refresh. Flight returns to GREEN if all other
signals are healthy. To clear the demo early or clean up afterwards, run

```bash
curl -fsS -X POST "$flight/chaos/reset"
curl -fsS "$flight/chaos"
```

Confirm `active` is empty. Reset clears faults but leaves cumulative counters intact.
If a failure counter remains above its threshold, restart that mock for a clean baseline.
[Stop and remove the monitor](#stop-restart-and-rebuild) and press Ctrl+C in each
Maven terminal, starting with Flight.

## REST API

`GET /api/v1/services` reads stored snapshots without polling or advancing check times.
Both parameters default independently to `all`. `healthType` selects checks and
`criticality` selects metrics by configured severity. All services and signals are
returned, with `includedInScope` marking which signals affect `status` and `reason`.

```bash
api=http://127.0.0.1:8080/api/v1/services
curl -fsS "$api"
curl -fsS "$api?healthType=startup"
curl -fsS "$api?healthType=readiness"
curl -fsS "$api?healthType=liveness"
curl -fsS "$api?criticality=amber"
curl -fsS "$api?criticality=red"
curl -fsS "$api?healthType=readiness&criticality=red"
```

A failed target still yields HTTP 200. Unknown keys, duplicate parameters, empty
values or unsupported values (including wrong case) yield 400. See the
[OpenAPI specification](contracts/openapi.yaml), [JSON examples](contracts/examples/)
and [scope rules](contracts/README.md).

## Local development

Run the [Quarkus backend](backend/README_BACK.md) and [Vite frontend](frontend/vite.config.ts)
in separate terminals on ports 8080 and 5173. Stop the Docker monitor first.
The sample expects Flight on host port 8081. With Flight stopped, expect a RED row.

```bash
(cd backend && MONITOR_CONFIG_FILE=../services.yaml mvn quarkus:dev)
```

```bash
(cd frontend && npm ci && npm run dev)
```

Open <http://localhost:5173/> or the URL printed by Vite. Its `/api` proxy targets
`http://localhost:8080`. Both builds use the real API by default. To change the
client API root, set `VITE_API_BASE_URL` to a URL ending in `/api`. The client appends
`/v1/services`. For a standalone UI with synthetic data, stop Vite and run

```bash
(cd frontend && VITE_USE_MOCKS=true npm run dev)
```

Vite reads these settings at startup or build time. The combined image serves the
compiled frontend directly from Quarkus, without the development proxy.

## Testing

Stop development servers before clean builds. The backend tests use isolated local
targets. These commands also build both production artifacts.

```bash
(cd backend && mvn -B clean verify)
(cd frontend && npm ci && npm run typecheck && npm test && npm run build)
```

The local test run on 27 December 2026 passed **55 backend tests and 28 frontend
tests**. Counts depend on the checkout. The builds produce `backend/target/quarkus-app/`
and `frontend/dist/`. Run the [combined Docker build](#build-the-docker-image)
separately, then [start the container](#run-the-docker-container) with external YAML.

### Smoke tests

```bash
base=http://127.0.0.1:8080
curl -fsS "$base/"
curl -fsS "$base/api/v1/services"
curl -fsS -H 'Accept: application/json' "$base/q/openapi"
curl -fsS "$base/q/health/live"
curl -fsS "$base/q/health/ready"
```

Expect dashboard HTML, a JSON service list, an OpenAPI document describing the GET
route and two UP probes. Open the dashboard, expand a row and compare the reason
with the JSON. After a polling interval, refresh and check that `lastCheckedAt` advances.

## CI

[GitHub Actions](.github/workflows/ci.yml) runs on every push and on pull requests
targeting `main`.

- **Backend** uses Temurin 21 and `mvn -B clean verify`.
- **Frontend** uses Node 22, runs `npm ci`, typecheck, tests and build, then uploads `frontend-dist`.
- **Docker** waits for both jobs and builds the combined image tagged with the commit SHA.

Browser tests, IBM integration and container smoke tests are separate local checks.
The workflow does not publish or deploy the image.

## MVP limitations and design decisions

- Only the latest per-service snapshots are held in memory. Restarting clears them
  and reloads the YAML. There is no history or live configuration reload.
- Metrics use Prometheus text with one finite sample per exact name. There is no
  PromQL, label selection or series aggregation.
- Both Counter and Gauge use the absolute sampled value. Rates, deltas and time
  windows are unsupported. Thresholds on one metric use **OR** and share a single
  criticality. Use distinct IDs to watch the same sample at two severities.
- A missing metric, pending result or empty selection can give a nullable status.
  A selected red condition still wins. See [Monitoring](backend/MONITORING.md).
- Optional log-pattern monitoring (CFG-08) is outside this MVP.

## Troubleshooting

| Symptom | What to check |
| --- | --- |
| Docker daemon unavailable | Run `docker info`. Start Docker and check your account's access to the daemon. |
| Port or container name in use | Check `docker ps -a`. Stop an earlier monitor or change the host port in bridge mode and use it in the browser. Host mode needs port 8080 free. |
| Container exits on startup | Run `docker logs health-monitor`. Check the mounted filename and the absolute container path in `MONITOR_CONFIG_FILE`. |
| Invalid YAML | Fix the reported field, case, duplicate keys or missing environment references using the [schema](contracts/configuration.md). Restart the container. |
| Mount permission denied | Check directory traversal and file read access for UID 10001. On enforcing SELinux, see [mount options](#run-the-docker-container). |
| Target unreachable | Check where `localhost` resolves. For host mocks follow [Linux networking](#docker-networking) and repeat the three IBM readiness checks. Start missing mocks in order. |
| Kafka cannot connect | Start Weather first and check its Dev Services log. If discovery fails, pass the exact `-Dkafka.bootstrap.servers=localhost:PORT` it reports to Flight, using the allocated port. |
| Metric missing | Inspect `curl -fsS -H 'Accept: text/plain' http://127.0.0.1:8081/q/metrics` for Flight. Match the exact name and suffix. Multiple series are ambiguous. |
| UNDETERMINED | Check the reason, restore both default filters and wait for a full cycle. Investigate pending checks and metric errors. Missing samples are distinct from zero. |
| REST request times out | Run the [smoke tests](#smoke-tests) and check container logs and Vite proxy. The dashboard cancels the request after 10 seconds, retains any previous snapshot and retries after 30 s. Use **Refresh now** to retry sooner. A target TIMEOUT uses the separate YAML timeout. |

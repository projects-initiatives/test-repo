# Health Monitoring Platform

Run the following commands from the repository root. The [backend guide](backend/README_BACK.md)
covers the REST API. See [Monitoring](backend/MONITORING.md) and the
[configuration contract](contracts/configuration.md) for polling and YAML validation.

## Development and isolated builds

Use JDK 21, Maven 3.9 and Node.js 22.12+ with npm. Start the two development
servers in separate terminals. Vite serves the UI on port 5173 and proxies
`/api` to Quarkus on port 8080.

```sh
(cd backend && MONITOR_CONFIG_FILE=../services.yaml mvn quarkus:dev)
```

```sh
(cd frontend && npm ci && npm run dev)
```

Run the checks separately before building a release. Maven tests use isolated
configuration and require neither Node.js nor running IBM services.

```sh
(cd backend && mvn clean verify)
(cd frontend && npm ci && npm test && npm run build)
```

These produce the standalone backend in `backend/target/quarkus-app/` and
the static site in `frontend/dist/`. The current UI defaults to mock data.
Its provisional API client still needs integration with `/api/v1/services`.

## Combined production build (ARCH-02)

Use Docker with BuildKit. The repository root is the build context.
No local Java or Node.js installation is required for this command.

```sh
docker build -f backend/src/main/docker/Dockerfile.jvm -t health-monitor:integration .
```

The Node stage installs locked dependencies with `npm ci` and runs the TypeScript
check and Vite build. The Maven stage copies the fresh dist into
`src/main/resources/META-INF/resources/` before packaging Quarkus with tests
skipped. Host build outputs are excluded. The Java 21 JRE stage runs the entire
fast-jar distribution from `/app` as UID/GID 10001. One Quarkus process serves
the UI, REST API and health endpoints and runs Monitoring.

## Run with external configuration

Use a dedicated configuration directory. The following example copies the
sample on first use. Make sure UID 10001 can traverse the directory and read
the file. On SELinux hosts, use `:ro,Z` in place of `:ro` only for a dedicated
private directory that Docker may relabel.

```sh
config_dir=$(mktemp -d)
chmod 755 "$config_dir"
install -m 644 services.yaml "$config_dir/services.yaml"
docker run --rm --name health-monitor -p 127.0.0.1:8080:8080 \
  -v "$config_dir:/config:ro" \
  -e MONITOR_CONFIG_FILE=/config/services.yaml health-monitor:integration
```

The image defaults to `MONITOR_CONFIG_FILE=/config/services.yaml`. To select
another file, mount its directory and set the variable to its container path.
Restart after changes. Missing or invalid configuration prevents startup.
For an empty dashboard use `monitor: {services: []}`.

Keep secrets outside the build context and YAML. For a reference such as
`authRef: "${SERVICE_TOKEN}"`, supply the variable at runtime from a
secret manager or add `-e SERVICE_TOKEN` before the image name with the
variable already exported. Use HTTPS with certificate verification enabled
for secret references. Restrict access to container environment metadata.

In bridge mode, the sample's localhost refers to the monitor container.
Expect an unreachable Flight Service until you configure a reachable target.
Use service DNS names on a shared Docker network or host.docker.internal
for host services (add `--add-host=host.docker.internal:host-gateway` on
Linux and configure the YAML base URLs accordingly). The services must
listen on an interface reachable from the container.

## IBM mock services on Linux

With the original repository checked out alongside this repository and Docker
running, install the chaos module once. Start each service in its own terminal
in the order below. Kafka and PostgreSQL are provided by the mocks' Quarkus
Dev Services. Flight uses synthetic data and scheduled faults are disabled.

```sh
(cd ../health-monitoring-mock-services && mvn install -pl chaos-module -DskipTests)
(cd ../health-monitoring-mock-services/city-service && mvn quarkus:dev -Ddebug=false -Dquarkus.http.host=127.0.0.1 -Dchaos.schedule.enabled=false)
(cd ../health-monitoring-mock-services/weather-service && mvn quarkus:dev -Ddebug=false -Dquarkus.http.host=127.0.0.1 -Dchaos.schedule.enabled=false)
(cd ../health-monitoring-mock-services/flight-service && mvn quarkus:dev -Ddebug=false -Dquarkus.http.host=127.0.0.1 -Dchaos.schedule.enabled=false -Dflight.mock-data=true -Dflight.max-per-poll=1)
```

Wait for Weather to start before launching Flight. If Kafka discovery fails,
append the exact `-Dkafka.bootstrap.servers=localhost:PORT` option printed
by Weather Dev Services to the Flight command, using its allocated port.

Stop the previous monitor before reusing port 8080. For a local Linux test,
host networking lets the supplied YAML reach Flight, Weather and City on
host loopback ports 8081, 8082 and 8083. Bind the monitor to loopback and
omit port publishing. Apply the SELinux mount option above if needed.

```sh
config_dir=$(mktemp -d)
chmod 755 "$config_dir"
install -m 644 services-ibm-test.yaml "$config_dir/services-ibm-test.yaml"
docker run --rm --name health-monitor --network host \
  -e QUARKUS_HTTP_HOST=127.0.0.1 \
  -v "$config_dir:/config:ro" \
  -e MONITOR_CONFIG_FILE=/config/services-ibm-test.yaml health-monitor:integration
```

## Smoke tests

In another terminal, fetch the page and its generated assets, then check
the JSON snapshots, API description and both UP probes on the same origin.

```sh
base=http://127.0.0.1:8080
curl -fsS "$base/"
curl -fsS "$base/" | grep -oE 'assets/[^"]+\.(js|css)' | while read -r asset; do
  curl -fsS -o /dev/null -w "%{http_code} $asset %{content_type}\n" "$base/$asset"
done
curl -fsS "$base/api/v1/services"
curl -fsS "$base/api/v1/services?healthType=readiness&criticality=red"
curl -fsS -H 'Accept: application/json' "$base/q/openapi"
curl -fsS "$base/q/health/live"
curl -fsS "$base/q/health/ready"
```

Repeat the services request after a polling interval and compare
`lastCheckedAt`. Static file delivery alone does not verify UI behavior.
Stop the monitor with `docker stop health-monitor` and stop the mock
development servers with Ctrl+C in their terminals.

## Running the frontend locally

Use Node.js 22.12 or later with npm. From the repository root, run

```sh
cd frontend
npm ci
npm run dev
```

Open [http://localhost:5173](http://localhost:5173) or the local URL printed by Vite if the port is busy.
The development server uses mock data by default, so you can run it without the backend.

For subsequent runs, use `npm run dev` from `frontend/`. Run `npm ci` again if `package-lock.json` changes.
Press `Ctrl+C` to stop the server.

## Connecting the dashboard to the API

Production builds use the [services API](contracts/openapi.yaml) by default.
To use the same API during development, add the following line to `frontend/.env.local`
and restart `npm run dev` from `frontend/`.

```dotenv
VITE_USE_MOCKS=false
```

Vite proxies `/api` to `http://localhost:8080`. The backend must implement
`GET /api/v1/services?healthType=all&criticality=all`. To use another API root,
set `VITE_API_BASE_URL` to the URL ending in `/api` (the client appends `/v1/services`).
Set `VITE_USE_MOCKS=true` to explicitly use local data. Vite reads these settings
at startup or build time.

The dashboard refreshes on filter changes, on **Refresh now**, and 30 seconds after
each request completes. Refreshing reads the latest snapshot without triggering a poll.

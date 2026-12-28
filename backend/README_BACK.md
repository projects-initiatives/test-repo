## Backend

Use JDK 21 and Maven 3.9. For the frontend, use Node.js 22.12+ with npm.
Stop the Docker monitor and start in the repository root.

### Development

```bash
cd backend
MONITOR_CONFIG_FILE=../services.yaml mvn quarkus:dev
```

In a separate terminal, start [Vite](http://localhost:5173/) from the repository root.

```bash
(cd frontend && npm ci && npm run dev)
```

Monitoring reads one YAML document at startup. The default is `services.yaml` in the process working directory. From `backend/`, use `../services.yaml` for the three IBM services or an absolute path. Restart after editing the file. Missing or invalid configuration prevents startup.

- [GET /api/v1/services](http://localhost:8080/api/v1/services) returns the latest snapshots without starting a poll.
- [OpenAPI](http://localhost:8080/q/openapi) serves the [shared contract](../contracts/openapi.yaml). Maven packages this file as `META-INF/openapi.yaml`. Keep the sibling `contracts/` directory available when building.
- [Swagger UI](http://localhost:8080/q/swagger-ui) is available in development. Expand the GET operation and select **Try it out** to set both filters.

The monitor exposes its own [readiness](http://localhost:8080/q/health/ready)
and [liveness](http://localhost:8080/q/health/live) independently of target failures.

### Requests

Each optional filter defaults to `all`. Use `all`, `startup`, `readiness` or `liveness` for `healthType` and `all`, `amber` or `red` for `criticality`. Values are case-sensitive. Empty, repeated or unknown parameters and invalid values return HTTP 400.

```bash
curl -i http://localhost:8080/api/v1/services
curl -i 'http://localhost:8080/api/v1/services?healthType=readiness&criticality=red'
curl -i 'http://localhost:8080/api/v1/services?criticality=invalid'
curl -H 'Accept: application/json' http://localhost:8080/q/openapi
```

The API returns every configured service. Signals start as PENDING. Polling updates snapshots independently of GET. A failed target remains in the HTTP 200 response. Excluded checks and metrics stay visible with `includedInScope: false`. See the [examples](../contracts/examples/) for populated responses.

### Tests and production build

Stop the development servers. From the repository root, test and build the frontend.

```bash
(cd frontend && npm ci && npm run typecheck && npm test && npm run build)
```

From `backend/`, test, build and run the backend. Maven tests use isolated local targets and require no operator configuration or external services.

```bash
mvn -B clean verify
MONITOR_CONFIG_FILE=../services.yaml java -jar target/quarkus-app/quarkus-run.jar
```

The packaged application exposes the REST API and OpenAPI on port 8080. Swagger UI is disabled in production by default.

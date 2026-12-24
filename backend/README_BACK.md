## Backend

Use Java 21 and Maven. Start in the repository root.

### Development

```bash
cd backend
mvn quarkus:dev
```

- [GET /api/v1/services](http://localhost:8080/api/v1/services) returns the latest snapshots without starting a poll.
- [OpenAPI](http://localhost:8080/q/openapi) serves the [shared contract](../contracts/openapi.yaml). Maven packages this file as `META-INF/openapi.yaml`. Keep the sibling `contracts/` directory available when building.
- [Swagger UI](http://localhost:8080/q/swagger-ui) is available in development. Expand the GET operation and select **Try it out** to set both filters.

### Requests

Each optional filter defaults to `all`. Use `all`, `startup`, `readiness` or `liveness` for `healthType` and `all`, `amber` or `red` for `criticality`. Values are case-sensitive. Empty, repeated or unknown parameters and invalid values return HTTP 400.

```bash
curl -i http://localhost:8080/api/v1/services
curl -i 'http://localhost:8080/api/v1/services?healthType=readiness&criticality=red'
curl -i 'http://localhost:8080/api/v1/services?criticality=invalid'
curl -H 'Accept: application/json' http://localhost:8080/q/openapi
```

Monitoring is currently a scaffold. Valid requests return HTTP 200 with the effective scope and an empty `services` array until Monitoring publishes snapshots. See the [examples](../contracts/examples/) for populated responses.

### Tests and production build

From `backend/`, run `mvn test` for tests or `mvn verify` for tests and a full build. To build and start the packaged application, stop dev mode first.

```bash
mvn clean package
java -jar target/quarkus-app/quarkus-run.jar
```

The packaged application exposes the REST API and OpenAPI on port 8080. Swagger UI is disabled in production by default.

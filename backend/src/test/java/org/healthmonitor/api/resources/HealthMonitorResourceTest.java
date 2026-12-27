package org.healthmonitor.api.resources;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.healthmonitor.api.ServicesResponse;
import org.healthmonitor.model.CheckError;
import org.healthmonitor.model.HealthCheckResult;
import org.healthmonitor.model.Scope;
import org.healthmonitor.model.ServiceSnapshot;
import org.healthmonitor.model.contract.MonitoringDataProvider;
import org.healthmonitor.model.enums.CriticalityScope;
import org.healthmonitor.model.enums.ErrorType;
import org.healthmonitor.model.enums.HealthOutcome;
import org.healthmonitor.model.enums.HealthScope;
import org.healthmonitor.model.enums.HealthType;
import org.healthmonitor.model.enums.ServiceStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@QuarkusTest
@TestProfile(HealthMonitorResourceTest.Profile.class)
class HealthMonitorResourceTest {
    private final JsonMapper mapper = new JsonMapper();

    @Inject
    StubProvider stub;

    public static class Profile implements QuarkusTestProfile {
        @Override
        public boolean disableApplicationLifecycleObservers() {
            // The alternative replaces CDI injection but does not suppress StartupEvent.
            return true;
        }

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(StubProvider.class);
        }
    }

    @Alternative
    @Singleton
    public static class StubProvider implements MonitoringDataProvider {
        private final List<Scope> calls = new CopyOnWriteArrayList<>();
        private volatile MonitoringDataProvider delegate;

        @Override
        public List<ServiceSnapshot> getSnapshots(Scope scope) {
            calls.add(scope);
            return delegate.getSnapshots(scope);
        }
    }

    private void installProvider(MonitoringDataProvider provider) {
        stub.calls.clear();
        stub.delegate = provider;
    }

    private String request(String query, int status) {
        return given().urlEncodingEnabled(false)
                .get("/api/v1/services" + query)
                .then().statusCode(status).contentType("application/json")
                .extract().asString();
    }

    @ParameterizedTest
    @CsvSource({"empty.json, ''", "services.json, ''", "services-incomplete.json, ''",
            "services-filtered.json, ?criticality=red"})
    void returnsProviderDataUnchanged(String file, String query) {
        var json = mapper.readTree(getClass().getResourceAsStream("/examples/" + file));
        var expected = mapper.treeToValue(json, ServicesResponse.class);
        installProvider(scope -> expected.services());

        assertEquals(json, mapper.readTree(request(query, 200)));
        assertEquals(List.of(expected.scope()), stub.calls);
    }

    @Test
    void preservesExcludedHealthFailureAndProviderReason() {
        var time = Instant.parse("2026-12-16T15:00:00.123Z");
        var readiness = new HealthCheckResult(HealthType.READINESS, "/ready", HealthOutcome.ERROR,
                null, time, 500L, new CheckError(ErrorType.TIMEOUT, "Request timed out."), false);
        var liveness = new HealthCheckResult(HealthType.LIVENESS, "/live", HealthOutcome.UP,
                200, time, 0L, null, true);
        var snapshot = new ServiceSnapshot("example", "Example", "http://example.test", 10,
                ServiceStatus.GREEN, "The selected /live check passed.", time, time,
                List.of(readiness, liveness), List.of());
        installProvider(scope -> List.of(snapshot));

        var json = mapper.readTree(request("?healthType=liveness&criticality=red", 200));
        assertEquals(List.of(new Scope(HealthScope.LIVENESS, CriticalityScope.RED)), stub.calls);
        assertEquals("GREEN", json.at("/services/0/status").asString());
        assertEquals(snapshot.reason(), json.at("/services/0/reason").asString());
        assertEquals(mapper.readTree("""
                [
                  {"type":"READINESS","endpoint":"/ready","outcome":"ERROR","httpStatus":null,
                   "checkedAt":"2026-12-16T15:00:00.123Z","durationMs":500,"includedInScope":false,
                   "error":{"category":"TIMEOUT","message":"Request timed out."}},
                  {"type":"LIVENESS","endpoint":"/live","outcome":"UP","httpStatus":200,
                   "checkedAt":"2026-12-16T15:00:00.123Z","durationMs":0,"includedInScope":true,"error":null}
                ]
                """), json.at("/services/0/healthChecks"));
    }

    @ParameterizedTest
    @CsvSource({"'', ALL, ALL",
            "?healthType=startup, STARTUP, ALL",
            "?criticality=amber, ALL, AMBER",
            "?healthType=liveness&criticality=amber, LIVENESS, AMBER",
            "?criticality=red&healthType=readiness, READINESS, RED",
            "?%68ealthType=%72eadiness&criticality=all, READINESS, ALL",
            "?healthType=all&criticality=all, ALL, ALL"})
    void passesDecodedFiltersToProvider(String query, HealthScope healthType, CriticalityScope criticality) {
        installProvider(scope -> List.of());
        var expected = new Scope(healthType, criticality);
        var response = mapper.readTree(request(query, 200));
        assertEquals(mapper.valueToTree(new ServicesResponse(expected, List.of())), response);
        assertEquals(List.of(expected), stub.calls);
    }

    @ParameterizedTest
    @ValueSource(strings = {"healthType", "healthType=", "criticality", "criticality=",
            "healthType=READINESS", "criticality=RED", "healthType=red", "criticality=green",
            "healthType=%20startup", "criticality=red%20", "criticality=amber,red",
            "other=secret", "HealthType=all", "healthType=all&token=secret",
            "healthType=all&healthType=all", "healthType=all&%68ealthType=all",
            "criticality=red&criticality=amber", "criticality=red&criticality=",
            "healthType=readiness&criticality=secret", "healthType=secret&criticality=all"})
    void rejectsInvalidQueryBeforeReadingSnapshots(String query) {
        installProvider(scope -> List.of());
        var error = mapper.readTree(request("?" + query, 400));
        assertEquals(1, error.size());
        assertTrue(error.path("message").isString());
        var message = error.path("message").asString();
        assertFalse(message.isBlank());
        assertFalse(message.contains("secret"));
        assertTrue(stub.calls.isEmpty());
    }

    @Test
    void hidesProviderExceptionDetails() {
        installProvider(scope -> {
            throw new IllegalArgumentException("Connection failed: https://user:secret@example.test"
                    + "\n at example.Provider.getSnapshots(Provider.java:42)");
        });
        assertEquals(mapper.readTree("{\"message\":\"Unable to retrieve services\"}"),
                mapper.readTree(request("", 500)));
        assertEquals(List.of(new Scope(HealthScope.ALL, CriticalityScope.ALL)), stub.calls);
    }
}

package org.healthmonitor.api.resources;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;

@QuarkusTest
@TestProfile(EmptyMonitoringApiTest.Profile.class)
class EmptyMonitoringApiTest {
    public static class Profile implements QuarkusTestProfile {
        @Override public List<TestResourceEntry> testResources() {
            return List.of(new TestResourceEntry(MonitoringApiTest.Targets.class, Map.of("empty", "true")));
        }
    }

    @Test void emptyDeploymentKeepsEffectiveScope() {
        given().get("/api/v1/services?criticality=red").then().statusCode(200)
                .body("scope.healthType", equalTo("all"))
                .body("scope.criticality", equalTo("red"))
                .body("services", empty());
    }
}

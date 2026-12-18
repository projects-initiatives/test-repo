package org.healthmonitor.model;

import org.healthmonitor.api.ApiError;
import org.healthmonitor.api.ServicesResponse;
import org.healthmonitor.model.enums.CriticalityScope;
import org.healthmonitor.model.enums.HealthScope;
import org.healthmonitor.model.enums.ThresholdOperator;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ContractTest {
    private final JsonMapper mapper = new JsonMapper();

    @Test
    void wireValues() {
        checkValues(HealthScope.values(), "all", "startup", "readiness", "liveness");
        checkValues(CriticalityScope.values(), "all", "amber", "red");
        checkValues(ThresholdOperator.values(), ">", ">=", "<", "<=");
    }

    private void checkValues(Enum<?>[] constants, String... expected) {
        assertEquals(List.of(expected), Arrays.stream(constants)
                .map(value -> mapper.convertValue(value, String.class)).toList());
        for (int i = 0; i < constants.length; i++) {
            assertEquals(constants[i], mapper.convertValue(expected[i], constants[i].getDeclaringClass()));
        }
    }

    @Test
    void completeResponsesRoundTripWithExplicitNulls() {
        for (String file : List.of("services.json", "services-filtered.json",
                "services-incomplete.json", "empty.json")) {
            var json = mapper.readTree(Path.of("..", "contracts", "examples", file).toFile());
            var response = mapper.treeToValue(json, ServicesResponse.class);
            assertEquals(json, mapper.readTree(mapper.writeValueAsBytes(response)), file);
        }
        var error = mapper.readTree("{\"message\":\"Invalid healthType\"}");
        assertEquals(error, mapper.valueToTree(mapper.treeToValue(error, ApiError.class)));
    }

    @Test
    void publishedListsAreImmutable() {
        var response = mapper.readValue(Path.of("..", "contracts", "examples", "services.json").toFile(),
                ServicesResponse.class);
        var service = response.services().getFirst();
        assertThrows(UnsupportedOperationException.class, () -> response.services().clear());
        assertThrows(UnsupportedOperationException.class, () -> service.healthChecks().clear());
        assertThrows(UnsupportedOperationException.class, () -> service.metrics().clear());
        assertThrows(UnsupportedOperationException.class, () -> service.metrics().getFirst().thresholds().clear());
    }
}

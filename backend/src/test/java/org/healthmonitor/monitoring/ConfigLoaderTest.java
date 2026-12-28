package org.healthmonitor.monitoring;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class ConfigLoaderTest {
    @TempDir Path temp;
    private MonitorConfig parse(String text) throws Exception {
        Path file = temp.resolve("services.yaml"); Files.writeString(file,text);
        return ConfigLoader.load(file, name -> name.equals("TOKEN") ? "secret-value" : null);
    }
    @Test void sampleAndDefaults() throws Exception {
        var config = ConfigLoader.load(Path.of("..","services-mocks.yaml"));
        var flight = config.services().getFirst();
        assertEquals("http://localhost:8081",flight.origin().toString());
        assertEquals(10,flight.intervalSeconds());
        assertEquals(3,flight.checks().size());
        assertEquals("flight-errors",flight.metrics().getFirst().id());
        assertTrue(parse("monitor: {services: []}").services().isEmpty());
    }
    @Test void ibmDemoTargets() {
        var services = ConfigLoader.load(Path.of("..", "services-ibm-test.yaml")).services();
        var ids = java.util.List.of("flight-service", "weather-service", "city-service");
        assertEquals(ids, services.stream().map(MonitorConfig.Service::id).toList());
        for (int i = 0; i < services.size(); i++) {
            var service = services.get(i);
            assertEquals("http://127.0.0.1:" + (8081 + i), service.origin().toString());
            assertEquals(3 + i, service.intervalSeconds());
            assertEquals(2, service.connection().timeoutSeconds());
            assertEquals(3, service.checks().size());
            assertEquals(3, service.metrics().size());
        }
    }
    private static final String VALID = """
            monitor:
              services:
                - id: test
                  name: Test
                  baseUrl: localhost
                  healthEndpoints:
                    - type: readiness
                      path: /ready
            """;
    @Test void strictRules() throws Exception {
        var service = parse(VALID).services().getFirst();
        assertEquals(30,service.intervalSeconds());
        assertEquals(5,service.connection().timeoutSeconds());
        for (String yaml : new String[]{"monitor: {}", "monitor: {services: null}","monitor: {services: [], services: []}", "monitor: {services: []}\n---\nmonitor: {services: []}", VALID.replace("id: test","id: 'bad id'"),VALID.replace("readiness","READINESS"),VALID.replace("/ready","/../ready"),VALID.replace("baseUrl: localhost","baseUrl: http://user:pass@localhost"),VALID.replace("name: Test","name: Test\n      interval: 1m"),VALID.replace("name: Test","name: Test\n      port: '8081'"),VALID.replace("name: Test","name: Test\n      unexpected: abc")})
            assertThrows(IllegalArgumentException.class,()->parse(yaml),yaml);
    }
    @Test void credentialsAreResolvedWithoutLeaking() throws Exception {
        String input = VALID.replace("localhost", "https://localhost").replace("name: Test","name: Test\n      connection:\n        authRef: '${TOKEN}'");
        assertEquals("Bearer secret-value",parse(input).services().getFirst().connection().headers().get("Authorization"));
        assertFalse(parse(input).toString().contains("secret-value"));
        var err = assertThrows(IllegalArgumentException.class,()->parse(input.replace("${TOKEN}","${MISSING_SECRET}")));
        assertFalse(err.getMessage().contains("MISSING_SECRET"));
    }
    @Test void secretReferencesRequireVerifiedHttpsButPlainHeadersWorkOnHttp() throws Exception {
        for (String field : new String[]{"authRef: '${TOKEN}'", "headers: {X-Key: '${TOKEN}'}"}) {
            String input = VALID.replace("name: Test", "name: Test\n      connection: {" + field + "}");
            String https = input.replace("localhost", "https://localhost");
            for (String unsafe : new String[]{input, https.replace("connection: {", "connection: {tlsVerify: false, ")}) {
                var error = assertThrows(IllegalArgumentException.class, () -> parse(unsafe));
                assertTrue(error.getMessage().contains("HTTPS"));
                assertFalse(error.getMessage().contains("TOKEN"));
                assertFalse(error.getMessage().contains("secret-value"));
            }
            assertFalse(parse(https).toString().contains("secret-value"));
        }
        var plain = parse(VALID.replace("name: Test", "name: Test\n      connection: {headers: {X-Client: monitor}}"));
        assertEquals("monitor", plain.services().getFirst().connection().headers().get("X-Client"));
    }
}

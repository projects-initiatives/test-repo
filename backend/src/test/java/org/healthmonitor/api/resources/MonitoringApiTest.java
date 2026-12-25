package org.healthmonitor.api.resources;

import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
@TestProfile(MonitoringApiTest.Profile.class)
class MonitoringApiTest {
    public static class Profile implements QuarkusTestProfile {
        @Override public List<TestResourceEntry> testResources() {
            return List.of(new TestResourceEntry(Targets.class));
        }
    }

    public static class Targets implements QuarkusTestResourceLifecycleManager {
        private HttpServer server;
        private Socket offline;
        private Path config;
        private boolean empty;

        @Override public void init(Map<String, String> args) {
            empty = Boolean.parseBoolean(args.get("empty"));
        }

        @Override public Map<String, String> start() {
            try {
                // Only write to this build's target directory, never an operator-supplied path.
                var pathInBuild = Path.of(Targets.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                        .getParent().resolve("monitor-integration.yaml").toAbsolutePath().normalize();
                String configured = System.getenv("MONITOR_CONFIG_FILE");
                if (configured == null || !pathInBuild.equals(Path.of(configured).toAbsolutePath().normalize())) {
                    throw new IllegalStateException("Run the integration test with Maven Surefire");
                }
                config = pathInBuild;
                if (empty) {
                    Files.writeString(config, "monitor: {services: []}\n");
                    return Map.of();
                }
                server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
                offline = new Socket();
                offline.bind(new InetSocketAddress("127.0.0.1", 0));
                var requests = new AtomicInteger();
                server.createContext("/", exchange -> {
                    String path = exchange.getRequestURI().getPath();
                    boolean down = path.equals("/down");
                    String body = switch (path) {
                        case "/count" -> Integer.toString(requests.get());
                        case "/amber" -> "errors_total 10\nactive 0\n";
                        case "/red" -> "errors_total 10\nactive 1\n";
                        case "/incomplete" -> "errors_total 10\n";
                        case "/down" -> "{\"status\":\"DOWN\"}";
                        case "/up" -> "{\"status\":\"UP\"}";
                        default -> throw new IOException("Unexpected path");
                    };
                    if (!path.equals("/count")) requests.incrementAndGet();
                    try (exchange) {
                        exchange.sendResponseHeaders(down ? 503 : 200, body.length());
                        exchange.getResponseBody().write(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    }
                });
                server.start();
                int port = server.getAddress().getPort();
                var yaml = new StringBuilder("monitor:\n  defaultInterval: 300s\n  services:\n");
                for (String id : List.of("amber", "red", "incomplete", "down", "offline")) {
                    yaml.append("""
                                - id: %s
                                  name: %s
                                  baseUrl: http://127.0.0.1:%d
                                  healthEndpoints:
                                    - {type: readiness, path: /%s}
                            """.formatted(id, id, id.equals("offline") ? offline.getLocalPort() : port,
                            id.equals("down") ? "down" : "up"));
                    if (!id.equals("offline") && !id.equals("down")) {
                        yaml.append("""
                                      metrics:
                                        - {id: errors, name: errors_total, type: Counter, endpoint: /%s, criticality: amber, thresholds: [{operator: ">=", value: 10}]}
                                        - {id: faults, name: active, type: Gauge, endpoint: /%s, criticality: red, thresholds: [{operator: ">", value: 0}]}
                                """.formatted(id, id));
                    }
                }
                Files.writeString(config, yaml);
                return Map.of("test.target.port", Integer.toString(port));
            } catch (Exception e) {
                stop();
                throw new IllegalStateException(e);
            }
        }

        @Override public void stop() {
            if (server != null) server.stop(0);
            try {
                if (offline != null) offline.close();
                if (config != null) Files.deleteIfExists(config);
            } catch (IOException e) { throw new UncheckedIOException(e); }
        }
    }

    @ConfigProperty(name = "test.target.port")
    int port;

    private final JsonMapper mapper = new JsonMapper();

    private JsonNode get(String query) {
        return mapper.readTree(given().get("/api/v1/services" + query)
                .then().statusCode(200).contentType("application/json").extract().asString());
    }

    private int calls() {
        return Integer.parseInt(given().get("http://127.0.0.1:" + port + "/count").asString());
    }

    @Test void servesRealSnapshotsWithoutPollingOnRead() throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        var all = get("");
        while (all.get("services").values().stream().anyMatch(s -> s.get("lastCheckedAt").isNull())
                && System.nanoTime() < deadline) {
            Thread.sleep(50);
            all = get("");
        }
        assertEquals(5, all.get("services").size());
        assertEquals("AMBER", all.at("/services/0/status").asString());
        assertEquals("RED", all.at("/services/1/status").asString());
        assertTrue(all.at("/services/2/status").isNull());
        assertEquals("METRIC_NOT_FOUND", all.at("/services/2/metrics/1/error/category").asString());
        assertEquals("DOWN", all.at("/services/3/healthChecks/0/outcome").asString());
        assertEquals(503, all.at("/services/3/healthChecks/0/httpStatus").asInt());
        assertEquals("RED", all.at("/services/3/status").asString());
        assertEquals("UNREACHABLE", all.at("/services/4/healthChecks/0/error/category").asString());
        assertEquals("RED", all.at("/services/4/status").asString());
        assertEquals(7, calls());

        var filtered = get("?healthType=liveness&criticality=red");
        assertEquals("liveness", filtered.at("/scope/healthType").asString());
        assertEquals("red", filtered.at("/scope/criticality").asString());
        var green = filtered.at("/services/0");
        assertEquals("GREEN", green.get("status").asString());
        assertEquals(2, green.get("metrics").size());
        assertFalse(green.at("/metrics/0/includedInScope").asBoolean());
        assertEquals("AMBER", green.at("/metrics/0/result").asString());
        assertTrue(green.at("/metrics/1/includedInScope").asBoolean());
        assertEquals("RED", filtered.at("/services/1/status").asString());
        assertTrue(filtered.at("/services/3/status").isNull());
        assertFalse(filtered.at("/services/3/healthChecks/0/includedInScope").asBoolean());
        assertEquals("DOWN", filtered.at("/services/3/healthChecks/0/outcome").asString());
        for (String key : List.of("lastCheckedAt", "lastEvaluatedAt")) {
            assertTrue(green.get(key).asString().endsWith("Z"));
            assertEquals(all.at("/services/0/" + key), green.get(key));
        }
        assertEquals(all, get(""));
        assertEquals(7, calls());
    }
}

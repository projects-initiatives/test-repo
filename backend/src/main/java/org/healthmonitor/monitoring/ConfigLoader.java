package org.healthmonitor.monitoring;

import org.healthmonitor.model.Threshold;
import org.healthmonitor.model.enums.*;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.representer.Representer;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import java.util.function.Function;
import static org.healthmonitor.monitoring.MonitorConfig.*;

/** Reads one YAML document, validates all fields and resolves connection secrets. */
final class ConfigLoader {
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9._-]+");
    private static final Pattern ENV = Pattern.compile("\\$\\{([A-Za-z_][A-Za-z0-9_]*)}");
    private static final Pattern TOKEN = Pattern.compile("[!#$%&'*+.^_`|~0-9A-Za-z-]+");
    private ConfigLoader() {}

    static MonitorConfig load(Path file) { return load(file, System::getenv); }

    static MonitorConfig load(Path file, Function<String, String> environment) {
        Object document;
        try (var reader = Files.newBufferedReader(file)) {
            LoaderOptions options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            options.setAllowRecursiveKeys(false);
            // Pass the same LoaderOptions to Yaml and SafeConstructor for strict duplicate checks.
            DumperOptions dumper = new DumperOptions();
            var docs = new Yaml(new SafeConstructor(options), new Representer(dumper), dumper, options).loadAll(reader).iterator();
            if (!docs.hasNext()) throw bad("monitor", "expected one nonempty YAML document");
            document = docs.next();
            if (docs.hasNext()) throw bad("monitor", "expected only one YAML document");
        } catch (IOException e) {
            throw bad("MONITOR_CONFIG_FILE", "file is missing or unreadable");
        } catch (org.yaml.snakeyaml.error.YAMLException e) {
            throw bad("monitor", "invalid YAML or duplicate mapping key");
        }
        var root = map(document, "root", "monitor");
        var monitor = map(required(root, "monitor", "root"), "monitor", "defaultInterval", "services");
        long defaultInterval = seconds(monitor, "defaultInterval", 30, "monitor");
        List<Service> services = new ArrayList<>();
        Set<String> serviceIds = new HashSet<>();
        var entries = list(required(monitor, "services", "monitor"), "monitor.services", false);
        for (int i = 0; i < entries.size(); i++) {
            String p = "monitor.services[" + i + "]";
            var s = map(entries.get(i), p, "id", "name", "baseUrl", "port", "interval", "connection", "healthEndpoints", "metrics");
            String id = id(s, "id", p);
            if (!serviceIds.add(id)) throw bad(p + ".id", "duplicate service ID");
            String name = string(s, "name", p);
            URI origin = origin(s, p);
            long interval = seconds(s, "interval", defaultInterval, p);
            Connection connection = connection(optional(s, "connection", Map.of()), p + ".connection", origin, environment);
            List<Health> checks = new ArrayList<>();
            Set<Health> checkIds = new HashSet<>();
            var checkEntries = list(required(s, "healthEndpoints", p), p + ".healthEndpoints", true);
            for (int j = 0; j < checkEntries.size(); j++) {
                String q = p + ".healthEndpoints[" + j + "]";
                var h = map(checkEntries.get(j), q, "type", "path");
                HealthType type = switch (string(h, "type", q)) {
                    case "startup" -> HealthType.STARTUP;
                    case "readiness" -> HealthType.READINESS;
                    case "liveness" -> HealthType.LIVENESS;
                    default -> throw bad(q + ".type", "expected startup, readiness or liveness");
                };
                var check = new Health(type, path(string(h, "path", q), q + ".path"));
                if (!checkIds.add(check)) throw bad(q, "duplicate check type and path");
                checks.add(check);
            }
            List<Metric> metrics = new ArrayList<>();
            Set<String> metricIds = new HashSet<>();
            var metricEntries = list(optional(s, "metrics", List.of()), p + ".metrics", false);
            for (int j = 0; j < metricEntries.size(); j++) {
                String q = p + ".metrics[" + j + "]";
                var m = map(metricEntries.get(j), q, "id", "name", "endpoint", "type", "unit", "criticality", "thresholds");
                String metricId = id(m, "id", q);
                if (!metricIds.add(metricId)) throw bad(q + ".id", "duplicate metric ID");
                String metricName = string(m, "name", q);
                if (!metricName.matches("[A-Za-z_:][A-Za-z0-9_:]*")) throw bad(q + ".name", "expected exact Prometheus sample name");
                String endpoint = path(string(m, "endpoint", q), q + ".endpoint");
                MetricType type = switch (string(m, "type", q)) {
                    case "Counter" -> MetricType.COUNTER;
                    case "Gauge" -> MetricType.GAUGE;
                    default -> throw bad(q + ".type", "expected Counter or Gauge");
                };
                CriticalityMetric criticality = switch (string(m, "criticality", q)) {
                    case "amber" -> CriticalityMetric.AMBER;
                    case "red" -> CriticalityMetric.RED;
                    default -> throw bad(q + ".criticality", "expected amber or red");
                };
                String unit = m.containsKey("unit") ? string(m, "unit", q) : null;
                var limits = list(required(m, "thresholds", q), q + ".thresholds", true);
                List<Threshold> thresholds = new ArrayList<>();
                for (int k = 0; k < limits.size(); k++) {
                    String t = q + ".thresholds[" + k + "]";
                    var limit = map(limits.get(k), t, "operator", "value");
                    ThresholdOperator operator = switch (string(limit, "operator", t)) {
                        case ">" -> ThresholdOperator.GT;
                        case ">=" -> ThresholdOperator.GTE;
                        case "<" -> ThresholdOperator.LT;
                        case "<=" -> ThresholdOperator.LTE;
                        default -> throw bad(t + ".operator", "unsupported comparison");
                    };
                    Object value = required(limit, "value", t);
                    if (!(value instanceof Number n) || !Double.isFinite(n.doubleValue())) throw bad(t + ".value", "expected finite number");
                    thresholds.add(new Threshold(operator, n.doubleValue()));
                }
                metrics.add(new Metric(metricId, metricName, endpoint, type, unit, criticality, thresholds));
            }
            services.add(new Service(id, name, origin, interval, connection, checks, metrics));
        }
        return new MonitorConfig(services);
    }

    private static Connection connection(Object value, String p, URI origin, Function<String,String> environment) {
        var c = map(value, p, "timeout", "tlsVerify", "headers", "authRef");
        long timeout = seconds(c, "timeout", 5, p);
        Object tls = optional(c, "tlsVerify", true);
        if (!(tls instanceof Boolean verify)) throw bad(p + ".tlsVerify", "expected boolean");
        boolean secureTransport = verify && "https".equals(origin.getScheme());
        if (c.containsKey("authRef") && !secureTransport) {
            throw bad(p + ".authRef", "authentication requires HTTPS with TLS verification");
        }
        var raw = optional(c, "headers", Map.of());
        if (!(raw instanceof Map<?,?> rawHeaders)) throw bad(p + ".headers", "expected mapping");
        Map<String,String> headers = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (var entry : rawHeaders.entrySet()) {
            String at = p + ".headers";
            if (!(entry.getKey() instanceof String key) || !TOKEN.matcher(key).matches()) throw bad(at, "invalid header name");
            String lower = key.toLowerCase(Locale.ROOT);
            if (!seen.add(lower)) throw bad(at, "duplicate header name");
            if (lower.equals("authorization")) throw bad(at, "use authRef for Authorization");
            if (Set.of("connection", "content-length", "expect", "host", "upgrade").contains(lower)) throw bad(at, "header is managed by the HTTP client");
            String text = text(entry.getValue(), at);
            // Environment references may contain secrets even under custom header names.
            if (ENV.matcher(text).matches() && !secureTransport) {
                throw bad(at, "environment references require HTTPS with TLS verification");
            }
            headers.put(key, resolve(text, at, environment, false));
        }
        if (c.containsKey("authRef")) headers.put("Authorization", "Bearer " + resolve(string(c, "authRef", p), p + ".authRef", environment, true));
        // Validate the same header constraints the JDK applies, without making a network request.
        try { var builder = java.net.http.HttpRequest.newBuilder(); headers.forEach(builder::header); }
        catch (IllegalArgumentException ex) { throw bad(p + ".headers", "invalid HTTP header value"); }
        return new Connection(timeout, verify, headers);
    }

    private static String resolve(String text, String at, Function<String,String> environment, boolean requiredRef) {
        var matcher = ENV.matcher(text);
        String result = text;
        if (matcher.matches()) {
            result = environment.apply(matcher.group(1));
            if (result == null || result.isBlank()) throw bad(at, "required environment value missing or blank");
        } else if (requiredRef || text.contains("${")) throw bad(at, "expected a whole environment reference");
        if (result.indexOf('\r') >= 0 || result.indexOf('\n') >= 0) throw bad(at, "header value contains a line break");
        return result;
    }

    private static URI origin(Map<?,?> s, String p) {
        String raw = string(s, "baseUrl", p);
        try {
            URI uri = URI.create(raw.contains("://") ? raw : "http://" + raw);
            if (!Set.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null || !(uri.getRawPath().isEmpty() || uri.getRawPath().equals("/"))) throw new IllegalArgumentException();
            int port = uri.getPort();
            if (port == 0 || port > 65535 || uri.getRawAuthority().endsWith(":")) throw new IllegalArgumentException();
            if (s.containsKey("port")) {
                Object v = s.get("port");
                if (port != -1 || !(v instanceof Integer || v instanceof Long || v instanceof java.math.BigInteger)) throw new IllegalArgumentException();
                long n = Long.parseLong(v.toString());
                if (n < 1 || n > 65535) throw new IllegalArgumentException();
                port = (int)n;
            }
            return new URI(uri.getScheme(), null, uri.getHost(), port, null, null, null);
        } catch (Exception e) { throw bad(p + ".baseUrl/port", "expected HTTP(S) origin or host with at most one valid port"); }
    }

    private static String path(String value, String p) {
        try {
            URI uri = URI.create(value);
            String decoded = uri.getPath();
            if (!value.startsWith("/") || value.startsWith("//") || uri.getRawAuthority() != null || uri.getRawQuery() != null || uri.getRawFragment() != null || !value.equals(uri.getRawPath()) || decoded.startsWith("//") || decoded.contains("\\") || Arrays.stream(decoded.split("/", -1)).anyMatch(s -> s.equals(".") || s.equals(".."))) throw new IllegalArgumentException();
            return value;
        } catch (IllegalArgumentException e) { throw bad(p, "expected absolute path without authority, query, fragment or dot segments"); }
    }

    private static Map<?,?> map(Object value, String p, String... allowed) {
        if (!(value instanceof Map<?,?> map)) throw bad(p, "expected mapping");
        Set<String> keys = Set.of(allowed);
        for (var e : map.entrySet()) {
            if (!(e.getKey() instanceof String key) || !keys.contains(key)) throw bad(p, "unknown field");
            if (e.getValue() == null) throw bad(p + "." + key, "explicit null is not permitted");
        }
        return map;
    }
    private static Object optional(Map<?,?> m, String key, Object fallback) { return m.containsKey(key) ? m.get(key) : fallback; }
    private static Object required(Map<?,?> map, String key, String p) {
        if (!map.containsKey(key) || map.get(key) == null) throw bad(p + "." + key, "required field");
        return map.get(key);
    }
    private static List<?> list(Object value, String p, boolean nonempty) {
        if (!(value instanceof List<?> list) || (nonempty && list.isEmpty())) throw bad(p, nonempty ? "expected nonempty list" : "expected list");
        return list;
    }
    private static String string(Map<?,?> m, String key, String p) { return text(required(m,key,p), p + "." + key); }
    private static String text(Object value, String p) {
        if (!(value instanceof String text) || text.isBlank()) throw bad(p, "expected nonblank string");
        return text;
    }
    private static String id(Map<?,?> m, String key, String p) {
        String id = string(m,key,p);
        if (!ID.matcher(id).matches()) throw bad(p + "." + key, "invalid ID");
        return id;
    }
    private static long seconds(Map<?,?> map, String key, long fallback, String p) {
        if (!map.containsKey(key)) return fallback;
        String at = p + "." + key;
        String value = text(map.get(key), at);
        try {
            if (!value.matches("[0-9]+s")) throw new NumberFormatException();
            long n = Long.parseLong(value.substring(0,value.length()-1));
            if (n <= 0) throw new NumberFormatException();
            return n;
        } catch (NumberFormatException e) { throw bad(at, "expected positive whole seconds, e.g. 30s"); }
    }
    private static IllegalArgumentException bad(String path, String rule) { return new IllegalArgumentException(path + ": " + rule); }
}

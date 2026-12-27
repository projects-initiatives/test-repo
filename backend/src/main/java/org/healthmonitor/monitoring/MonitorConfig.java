package org.healthmonitor.monitoring;

import org.healthmonitor.model.Threshold;
import org.healthmonitor.model.enums.*;
import java.net.URI;
import java.util.List;
import java.util.Map;

/** Internal, validated configuration; connection data must never be logged. */
record MonitorConfig(List<Service> services) {
    MonitorConfig { services = List.copyOf(services); }
    record Service(String id, String name, URI origin, long intervalSeconds,
                   Connection connection, List<Health> checks, List<Metric> metrics) {
        Service { checks = List.copyOf(checks); metrics = List.copyOf(metrics); }
    }
    record Connection(long timeoutSeconds, boolean tlsVerify, Map<String, String> headers) {
        Connection { headers = Map.copyOf(headers); }
        @Override public String toString() { return "Connection[redacted]"; }
    }
    record Health(HealthType type, String path) {}
    record Metric(String id, String name, String path, MetricType type, String unit,
                  CriticalityMetric criticality, List<Threshold> thresholds) {
        Metric { thresholds = List.copyOf(thresholds); }
    }
}

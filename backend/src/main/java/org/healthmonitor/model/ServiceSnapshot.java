package org.healthmonitor.model;

import org.healthmonitor.model.enums.ServiceStatus;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record ServiceSnapshot(
        String id,
        String name,
        String baseUrl,
        long intervalSeconds,
        ServiceStatus status,
        String reason,
        Instant lastCheckedAt,
        Instant lastEvaluatedAt,
        List<HealthCheckResult> healthChecks,
        List<MetricResult> metrics
) {
    public ServiceSnapshot {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(baseUrl, "baseUrl");
        Objects.requireNonNull(reason, "reason");
        if (intervalSeconds < 1) throw new IllegalArgumentException("Expected a positive interval");
        healthChecks = List.copyOf(healthChecks);
        if (healthChecks.isEmpty()) throw new IllegalArgumentException("Missing health checks");
        metrics = List.copyOf(metrics);
    }
}

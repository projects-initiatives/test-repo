package org.healthmonitor.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.healthmonitor.model.enums.CriticalityMetric;
import org.healthmonitor.model.enums.MetricOutcome;
import org.healthmonitor.model.enums.MetricType;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record MetricResult(
        String id,
        String name,
        String endpoint,
        MetricType type,
        Double value,
        String unit,
        @JsonProperty("criticality") CriticalityMetric criticalityMetric,
        List<Threshold> thresholds,
        MetricOutcome result,
        Instant sampledAt,
        Long durationMs,
        CheckError error,
        boolean includedInScope
) {
    public MetricResult {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(endpoint, "endpoint");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(criticalityMetric, "criticalityMetric");
        Objects.requireNonNull(result, "result");
        thresholds = List.copyOf(thresholds);
        if (thresholds.isEmpty()) throw new IllegalArgumentException("Missing thresholds");
        boolean pending = result == MetricOutcome.PENDING;
        boolean failed = result == MetricOutcome.ERROR;
        if (pending != (sampledAt == null) || pending != (durationMs == null)
                || (durationMs != null && durationMs < 0) || failed != (error != null)
                || (pending || failed) != (value == null) || (value != null && !Double.isFinite(value))) {
            throw new IllegalArgumentException("Inconsistent metric attempt");
        }
    }
}

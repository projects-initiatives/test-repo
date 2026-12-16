package org.healthmonitor.model;

import org.healthmonitor.model.enums.ErrorType;
import org.healthmonitor.model.enums.HealthOutcome;
import org.healthmonitor.model.enums.HealthType;

import java.time.Instant;
import java.util.Objects;

public record HealthCheckResult(
        HealthType type,
        String endpoint,
        HealthOutcome outcome,
        Integer httpStatus,
        Instant checkedAt,
        Long durationMs,
        CheckError error,
        boolean includedInScope
) {
    public HealthCheckResult {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(endpoint, "endpoint");
        Objects.requireNonNull(outcome, "outcome");
        if (error != null && (error.type() == ErrorType.METRIC_NOT_FOUND
                || error.type() == ErrorType.AMBIGUOUS_METRIC)) {
            throw new IllegalArgumentException("Metric error on a health check");
        }
        boolean pending = outcome == HealthOutcome.PENDING;
        if (pending != (checkedAt == null) || pending != (durationMs == null)
                || (durationMs != null && durationMs < 0)
                || (outcome == HealthOutcome.ERROR) != (error != null)
                || (pending && httpStatus != null)
                || (outcome != HealthOutcome.ERROR && !pending && httpStatus == null)
                || (httpStatus != null && (httpStatus < 100 || httpStatus > 599))) {
            throw new IllegalArgumentException("Inconsistent health attempt");
        }
    }
}

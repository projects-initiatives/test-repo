package org.healthmonitor.model;

import org.healthmonitor.model.enums.ThresholdOperator;

import java.util.Objects;

public record Threshold(
        ThresholdOperator operator,
        double value
) {
    public Threshold {
        Objects.requireNonNull(operator, "operator");
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Expected a finite threshold");
    }
}

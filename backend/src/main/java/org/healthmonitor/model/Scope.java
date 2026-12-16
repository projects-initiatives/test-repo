package org.healthmonitor.model;

import org.healthmonitor.model.enums.CriticalityScope;
import org.healthmonitor.model.enums.HealthScope;

import java.util.Objects;

public record Scope(
        HealthScope healthType,
        CriticalityScope criticality
) {
    public Scope {
        Objects.requireNonNull(healthType, "healthType");
        Objects.requireNonNull(criticality, "criticality");
    }
}

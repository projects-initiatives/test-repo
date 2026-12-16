package org.healthmonitor.model.enums;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum HealthScope {
    @JsonProperty("all") ALL,
    @JsonProperty("startup") STARTUP,
    @JsonProperty("readiness") READINESS,
    @JsonProperty("liveness") LIVENESS
}

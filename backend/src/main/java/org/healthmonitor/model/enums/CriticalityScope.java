package org.healthmonitor.model.enums;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum CriticalityScope {
    @JsonProperty("all") ALL,
    @JsonProperty("amber") AMBER,
    @JsonProperty("red") RED
}

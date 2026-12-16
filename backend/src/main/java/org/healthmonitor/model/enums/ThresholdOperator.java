package org.healthmonitor.model.enums;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum ThresholdOperator {
    @JsonProperty(">") GT,
    @JsonProperty(">=") GTE,
    @JsonProperty("<") LT,
    @JsonProperty("<=") LTE
}

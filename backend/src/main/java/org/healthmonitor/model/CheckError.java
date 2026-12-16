package org.healthmonitor.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.healthmonitor.model.enums.ErrorType;

import java.util.Objects;

public record CheckError(
        @JsonProperty("category") ErrorType type,
        String message
) {
    public CheckError {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(message, "message");
    }
}

package org.healthmonitor.api;

import java.util.Objects;

public record ApiError(String message) {
    public ApiError {
        Objects.requireNonNull(message, "message");
    }
}

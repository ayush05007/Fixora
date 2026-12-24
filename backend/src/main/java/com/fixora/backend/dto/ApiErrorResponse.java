package com.fixora.backend.dto;

import java.time.Instant;
import java.util.Objects;

public record ApiErrorResponse(
        int status,
        String error,
        String message,
        Instant timestamp
) {
    public ApiErrorResponse {
        Objects.requireNonNull(error, "error must not be null");
        Objects.requireNonNull(message, "message must not be null");
        Objects.requireNonNull(timestamp, "timestamp must not be null");
    }
}

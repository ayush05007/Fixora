package com.fixora.backend.dto;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record DiagnosticUnavailableResponse(
        String status,
        String message,
        List<DiagnosticComponent> requestedComponents,
        boolean comprehensive,
        Instant timestamp
) {
    public DiagnosticUnavailableResponse {
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(message, "message must not be null");
        Objects.requireNonNull(timestamp, "timestamp must not be null");
        if (requestedComponents == null || requestedComponents.isEmpty()) {
            throw new IllegalArgumentException("requestedComponents must not be null or empty");
        }
        requestedComponents = List.copyOf(requestedComponents);
    }
}

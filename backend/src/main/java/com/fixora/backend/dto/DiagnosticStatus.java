package com.fixora.backend.dto;

import java.time.Instant;
import java.util.Objects;

public record DiagnosticStatus(
        ScanStatus state,
        String message,
        Instant updatedAt
) {
    public DiagnosticStatus {
        Objects.requireNonNull(state, "Scan status state must not be null");
        Objects.requireNonNull(updatedAt, "Scan status updatedAt must not be null");
    }
}

package com.fixora.backend.dto;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public record ComponentDiagnosticResult(
        DiagnosticComponent component,
        ComponentStatus status,
        String summary,
        Map<String, Object> characteristics,
        List<String> evidence,
        Instant startedAt,
        Instant completedAt,
        String errorMessage
) {
    public static final String NOT_SUPPORTED_MESSAGE = "Not supported on this device";

    public ComponentDiagnosticResult {
        Objects.requireNonNull(component, "Diagnostic component must not be null");
        Objects.requireNonNull(status, "Component status must not be null");

        if (startedAt != null && completedAt != null && completedAt.isBefore(startedAt)) {
            throw new IllegalArgumentException("completedAt must not be before startedAt");
        }

        if ((status == ComponentStatus.FAILED || status == ComponentStatus.NOT_SUPPORTED)
                && characteristics != null) {
            throw new IllegalArgumentException(
                    "Characteristics must remain null when component status is " + status
            );
        }

        if (status == ComponentStatus.NOT_SUPPORTED && (summary == null || summary.isBlank())) {
            summary = NOT_SUPPORTED_MESSAGE;
        }

        if (characteristics != null) {
            characteristics = Collections.unmodifiableMap(new LinkedHashMap<>(characteristics));
        }

        evidence = (evidence == null) ? List.of() : List.copyOf(evidence);
    }

    public static ComponentDiagnosticResult pending(DiagnosticComponent component) {
        return new ComponentDiagnosticResult(
                component,
                ComponentStatus.PENDING,
                null,
                null,
                List.of(),
                null,
                null,
                null
        );
    }

    public static ComponentDiagnosticResult notSupported(
            DiagnosticComponent component,
            Instant startedAt,
            Instant completedAt
    ) {
        return new ComponentDiagnosticResult(
                component,
                ComponentStatus.NOT_SUPPORTED,
                NOT_SUPPORTED_MESSAGE,
                null,
                List.of(),
                startedAt,
                completedAt,
                null
        );
    }

    public static ComponentDiagnosticResult failed(
            DiagnosticComponent component,
            String errorMessage,
            Instant startedAt,
            Instant completedAt
    ) {
        return new ComponentDiagnosticResult(
                component,
                ComponentStatus.FAILED,
                null,
                null,
                List.of(),
                startedAt,
                completedAt,
                errorMessage
        );
    }
}

package com.fixora.backend.dto;

import java.time.Instant;
import java.util.Objects;

public record ComponentNotSupportedPayload(
        DiagnosticComponent component,
        String summary,
        Instant completedAt
) implements AgentMessagePayload {

    public ComponentNotSupportedPayload {
        Objects.requireNonNull(component, "component must not be null");
        Objects.requireNonNull(completedAt, "completedAt must not be null");
        if (summary == null || summary.isBlank()) {
            summary = ComponentDiagnosticResult.NOT_SUPPORTED_MESSAGE;
        }
    }

    @Override
    public AgentMessageType expectedType() {
        return AgentMessageType.COMPONENT_NOT_SUPPORTED;
    }
}

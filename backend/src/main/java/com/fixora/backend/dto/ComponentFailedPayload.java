package com.fixora.backend.dto;

import java.time.Instant;
import java.util.Objects;

public record ComponentFailedPayload(
        DiagnosticComponent component,
        String summary,
        Instant completedAt
) implements AgentMessagePayload {

    public ComponentFailedPayload {
        Objects.requireNonNull(component, "component must not be null");
        Objects.requireNonNull(completedAt, "completedAt must not be null");
        if (summary == null || summary.isBlank()) {
            summary = ComponentStatus.FAILED.getDisplayLabel();
        }
    }

    @Override
    public AgentMessageType expectedType() {
        return AgentMessageType.COMPONENT_FAILED;
    }
}

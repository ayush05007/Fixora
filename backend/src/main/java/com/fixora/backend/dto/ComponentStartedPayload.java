package com.fixora.backend.dto;

import java.time.Instant;
import java.util.Objects;

public record ComponentStartedPayload(
        DiagnosticComponent component,
        Instant startedAt
) implements AgentMessagePayload {

    public ComponentStartedPayload {
        Objects.requireNonNull(component, "component must not be null");
        Objects.requireNonNull(startedAt, "startedAt must not be null");
    }

    @Override
    public AgentMessageType expectedType() {
        return AgentMessageType.COMPONENT_STARTED;
    }
}

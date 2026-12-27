package com.fixora.backend.dto;

import java.util.Objects;

public record ComponentProgressPayload(
        DiagnosticComponent component,
        Integer percentComplete,
        String statusNote
) implements AgentMessagePayload {

    public static final int MAX_STATUS_NOTE_LENGTH = 500;

    public ComponentProgressPayload {
        Objects.requireNonNull(component, "component must not be null");
        if (percentComplete != null && (percentComplete < 0 || percentComplete > 100)) {
            throw new IllegalArgumentException("percentComplete must be between 0 and 100");
        }
        if (statusNote != null && statusNote.length() > MAX_STATUS_NOTE_LENGTH) {
            throw new IllegalArgumentException("statusNote exceeds maximum length");
        }
    }

    @Override
    public AgentMessageType expectedType() {
        return AgentMessageType.COMPONENT_PROGRESS;
    }
}

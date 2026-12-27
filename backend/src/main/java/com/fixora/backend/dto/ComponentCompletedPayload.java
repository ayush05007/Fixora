package com.fixora.backend.dto;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public record ComponentCompletedPayload(
        DiagnosticComponent component,
        String summary,
        Map<String, Object> characteristics,
        List<String> evidence,
        Instant completedAt
) implements AgentMessagePayload {

    public ComponentCompletedPayload {
        Objects.requireNonNull(component, "component must not be null");
        Objects.requireNonNull(completedAt, "completedAt must not be null");

        if (summary == null || summary.isBlank()) {
            summary = ComponentStatus.COMPLETED.getDisplayLabel();
        }
        if (characteristics != null) {
            characteristics = Collections.unmodifiableMap(new LinkedHashMap<>(characteristics));
        }
        evidence = (evidence == null) ? List.of() : List.copyOf(evidence);
    }

    @Override
    public AgentMessageType expectedType() {
        return AgentMessageType.COMPONENT_COMPLETED;
    }
}

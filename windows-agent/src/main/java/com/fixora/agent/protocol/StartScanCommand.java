package com.fixora.agent.protocol;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public record StartScanCommand(
        UUID messageId,
        UUID scanId,
        Instant timestamp,
        List<DiagnosticComponent> components
) {
    public StartScanCommand {
        Objects.requireNonNull(messageId, "messageId must not be null");
        Objects.requireNonNull(scanId, "scanId must not be null");
        Objects.requireNonNull(timestamp, "timestamp must not be null");

        if (components == null || components.isEmpty()) {
            throw new IllegalArgumentException("At least one diagnostic component must be requested");
        }
        Set<DiagnosticComponent> seen = new HashSet<>();
        for (DiagnosticComponent component : components) {
            if (component == null) {
                throw new IllegalArgumentException("Diagnostic component must not be null");
            }
            if (!seen.add(component)) {
                throw new IllegalArgumentException("Duplicate diagnostic component requested: " + component);
            }
        }
        components = List.copyOf(components);
    }
}

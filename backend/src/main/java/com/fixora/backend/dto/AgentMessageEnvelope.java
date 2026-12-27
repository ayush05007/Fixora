package com.fixora.backend.dto;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record AgentMessageEnvelope(
        AgentMessageType type,
        UUID messageId,
        UUID scanId,
        Instant timestamp,
        AgentMessagePayload payload
) {
    public AgentMessageEnvelope {
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(messageId, "messageId must not be null");
        Objects.requireNonNull(scanId, "scanId must not be null");
        Objects.requireNonNull(timestamp, "timestamp must not be null");
        Objects.requireNonNull(payload, "payload must not be null");

        if (!type.isSupported()) {
            throw new IllegalArgumentException("Message type is reserved and not supported: " + type);
        }
        if (payload.expectedType() != type) {
            throw new IllegalArgumentException(
                    "Payload type " + payload.expectedType() + " does not match envelope type " + type
            );
        }
    }
}

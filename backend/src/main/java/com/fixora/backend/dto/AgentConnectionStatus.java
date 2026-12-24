package com.fixora.backend.dto;

import java.time.Instant;
import java.util.Objects;

/**
 * Current connection state of the local Windows Diagnostic Agent.
 * Does not store secrets or pairing tokens.
 */
public record AgentConnectionStatus(
        AgentConnectionState state,
        String sessionId,
        Instant lastStateChangedAt
) {
    public AgentConnectionStatus {
        Objects.requireNonNull(state, "state must not be null");
        Objects.requireNonNull(lastStateChangedAt, "lastStateChangedAt must not be null");

        if (state == AgentConnectionState.DISCONNECTED && sessionId != null) {
            throw new IllegalArgumentException("sessionId must be null when Agent is DISCONNECTED");
        }
        if (state == AgentConnectionState.CONNECTED && (sessionId == null || sessionId.isBlank())) {
            throw new IllegalArgumentException("sessionId must not be null or blank when Agent is CONNECTED");
        }
    }

    public static AgentConnectionStatus disconnected(Instant timestamp) {
        return new AgentConnectionStatus(AgentConnectionState.DISCONNECTED, null, timestamp);
    }
}

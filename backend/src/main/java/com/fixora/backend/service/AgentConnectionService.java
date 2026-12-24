package com.fixora.backend.service;

import com.fixora.backend.dto.AgentConnectionState;
import com.fixora.backend.dto.AgentConnectionStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * Tracks the connection state of the single local Windows Diagnostic Agent session.
 * Starts DISCONNECTED and does not perform automatic reconnection.
 */
@Service
public class AgentConnectionService {

    private final ActiveScanTracker activeScanTracker;
    private AgentConnectionStatus currentStatus;

    public AgentConnectionService(ActiveScanTracker activeScanTracker) {
        this.activeScanTracker = activeScanTracker;
        this.currentStatus = AgentConnectionStatus.disconnected(Instant.now());
    }

    public synchronized AgentConnectionStatus getStatus() {
        return currentStatus;
    }

    public synchronized boolean isConnected() {
        return currentStatus.state() == AgentConnectionState.CONNECTED;
    }

    public synchronized AgentConnectionStatus markConnected(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("sessionId must not be null or blank");
        }
        if (currentStatus.state() == AgentConnectionState.CONNECTED) {
            throw new IllegalStateException("A Windows Diagnostic Agent session is already connected");
        }
        currentStatus = new AgentConnectionStatus(
                AgentConnectionState.CONNECTED,
                sessionId,
                Instant.now()
        );
        return currentStatus;
    }

    public synchronized boolean markDisconnected(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("sessionId must not be null or blank");
        }
        if (currentStatus.state() != AgentConnectionState.CONNECTED) {
            return false;
        }
        if (!sessionId.equals(currentStatus.sessionId())) {
            return false;
        }

        Instant disconnectedAt = Instant.now();
        currentStatus = AgentConnectionStatus.disconnected(disconnectedAt);
        activeScanTracker.interruptActiveScan(disconnectedAt);
        return true;
    }
}

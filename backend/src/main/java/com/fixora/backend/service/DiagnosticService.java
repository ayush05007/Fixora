package com.fixora.backend.service;

import com.fixora.backend.dto.ScanRequest;
import com.fixora.backend.dto.ScanResponse;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.UUID;

@Service
public class DiagnosticService {

    public static final String AGENT_DISCONNECTED_MESSAGE =
            "Windows Diagnostic Agent is not connected.";

    private final AgentMessageDispatcher agentMessageDispatcher;
    private final ActiveScanTracker activeScanTracker;

    public DiagnosticService(
            AgentMessageDispatcher agentMessageDispatcher,
            ActiveScanTracker activeScanTracker
    ) {
        this.agentMessageDispatcher = Objects.requireNonNull(agentMessageDispatcher);
        this.activeScanTracker = Objects.requireNonNull(activeScanTracker);
    }

    public ScanResponse requestScan(ScanRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Scan request must not be null");
        }
        return agentMessageDispatcher.dispatchStartScan(request);
    }

    public ScanResponse getScanStatus(UUID scanId) {
        if (scanId == null) {
            throw new IllegalArgumentException("scanId must not be null");
        }
        return activeScanTracker.getScanById(scanId)
                .orElseThrow(() -> new ScanNotFoundException("Scan not found"));
    }

    public static class AgentDisconnectedException extends RuntimeException {
        public AgentDisconnectedException(String message) {
            super(message);
        }
    }

    public static class ScanAlreadyRunningException extends RuntimeException {
        public ScanAlreadyRunningException(String message) {
            super(message);
        }
    }

    public static class ScanNotFoundException extends RuntimeException {
        public ScanNotFoundException(String message) {
            super(message);
        }
    }
}

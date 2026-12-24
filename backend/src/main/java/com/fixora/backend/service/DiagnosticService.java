package com.fixora.backend.service;

import com.fixora.backend.dto.DiagnosticUnavailableResponse;
import com.fixora.backend.dto.ScanRequest;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
public class DiagnosticService {

    public static final String AGENT_NOT_IMPLEMENTED_MESSAGE =
            "Diagnostic execution is not available yet because the Windows Diagnostic Agent has not been implemented.";

    public static final String AGENT_DISCONNECTED_MESSAGE =
            "Windows Diagnostic Agent is not connected.";

    private final AgentConnectionService agentConnectionService;

    public DiagnosticService(AgentConnectionService agentConnectionService) {
        this.agentConnectionService = agentConnectionService;
    }

    public DiagnosticUnavailableResponse requestScan(ScanRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Scan request must not be null");
        }
        if (!agentConnectionService.isConnected()) {
            throw new AgentDisconnectedException(AGENT_DISCONNECTED_MESSAGE);
        }
        return new DiagnosticUnavailableResponse(
                "NOT_IMPLEMENTED",
                AGENT_NOT_IMPLEMENTED_MESSAGE,
                request.components(),
                request.isComprehensive(),
                Instant.now()
        );
    }

    public static class AgentDisconnectedException extends RuntimeException {
        public AgentDisconnectedException(String message) {
            super(message);
        }
    }
}

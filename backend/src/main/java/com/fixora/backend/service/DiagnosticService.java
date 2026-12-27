package com.fixora.backend.service;

import com.fixora.backend.dto.ScanRequest;
import com.fixora.backend.dto.ScanResponse;
import org.springframework.stereotype.Service;

import java.util.Objects;

@Service
public class DiagnosticService {

    public static final String AGENT_DISCONNECTED_MESSAGE =
            "Windows Diagnostic Agent is not connected.";

    private final AgentMessageDispatcher agentMessageDispatcher;

    public DiagnosticService(AgentMessageDispatcher agentMessageDispatcher) {
        this.agentMessageDispatcher = Objects.requireNonNull(agentMessageDispatcher);
    }

    public ScanResponse requestScan(ScanRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Scan request must not be null");
        }
        return agentMessageDispatcher.dispatchStartScan(request);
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
}

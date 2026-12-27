package com.fixora.backend.dto;

import java.util.List;

public record StartScanPayload(List<DiagnosticComponent> components) implements AgentMessagePayload {

    public StartScanPayload {
        components = new ScanRequest(components).components();
    }

    @Override
    public AgentMessageType expectedType() {
        return AgentMessageType.START_SCAN;
    }
}

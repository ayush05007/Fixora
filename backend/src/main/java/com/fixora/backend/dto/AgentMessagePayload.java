package com.fixora.backend.dto;

public sealed interface AgentMessagePayload permits
        StartScanPayload,
        ComponentStartedPayload,
        ComponentProgressPayload,
        ComponentCompletedPayload,
        ComponentFailedPayload,
        ComponentNotSupportedPayload {

    AgentMessageType expectedType();
}

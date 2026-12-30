package com.fixora.agent.protocol;

public enum AgentMessageType {
    START_SCAN(true),

    COMPONENT_STARTED(true),
    COMPONENT_PROGRESS(true),
    COMPONENT_COMPLETED(true),
    COMPONENT_FAILED(true),
    COMPONENT_NOT_SUPPORTED(true),

    RECHECK_COMPONENT(false),
    RUN_ADVANCED_DIAGNOSTIC(false),
    VERIFY_FIX(false);

    private final boolean supported;

    AgentMessageType(boolean supported) {
        this.supported = supported;
    }

    public boolean isSupported() {
        return supported;
    }

    public boolean isReserved() {
        return !supported;
    }
}

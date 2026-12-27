package com.fixora.backend.dto;

public enum AgentMessageType {
    // Backend -> Agent
    START_SCAN(Direction.BACKEND_TO_AGENT, true),

    // Agent -> Backend
    COMPONENT_STARTED(Direction.AGENT_TO_BACKEND, true),
    COMPONENT_PROGRESS(Direction.AGENT_TO_BACKEND, true),
    COMPONENT_COMPLETED(Direction.AGENT_TO_BACKEND, true),
    COMPONENT_FAILED(Direction.AGENT_TO_BACKEND, true),
    COMPONENT_NOT_SUPPORTED(Direction.AGENT_TO_BACKEND, true),

    // Reserved for future use (recognised, not executable yet)
    RECHECK_COMPONENT(Direction.BACKEND_TO_AGENT, false),
    RUN_ADVANCED_DIAGNOSTIC(Direction.BACKEND_TO_AGENT, false),
    VERIFY_FIX(Direction.BACKEND_TO_AGENT, false);

    public enum Direction {
        BACKEND_TO_AGENT,
        AGENT_TO_BACKEND
    }

    private final Direction direction;
    private final boolean supported;

    AgentMessageType(Direction direction, boolean supported) {
        this.direction = direction;
        this.supported = supported;
    }

    public Direction getDirection() {
        return direction;
    }

    public boolean isSupported() {
        return supported;
    }

    public boolean isReserved() {
        return !supported;
    }
}

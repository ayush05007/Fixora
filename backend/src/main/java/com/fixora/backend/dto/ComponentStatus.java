package com.fixora.backend.dto;

public enum ComponentStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    NOT_SUPPORTED,
    FAILED;

    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED || this == NOT_SUPPORTED;
    }
}

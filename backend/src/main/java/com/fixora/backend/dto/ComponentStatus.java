package com.fixora.backend.dto;

public enum ComponentStatus {
    PENDING("Pending"),
    RUNNING("Running"),
    COMPLETED("Completed"),
    NOT_SUPPORTED("Not supported on this device"),
    FAILED("Failed");

    private final String displayLabel;

    ComponentStatus(String displayLabel) {
        this.displayLabel = displayLabel;
    }

    public String getDisplayLabel() {
        return displayLabel;
    }

    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED || this == NOT_SUPPORTED;
    }
}

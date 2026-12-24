package com.fixora.backend.dto;

public enum ScanStatus {
    PENDING("Pending"),
    RUNNING("Running"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    INTERRUPTED("Interrupted");

    private final String displayLabel;

    ScanStatus(String displayLabel) {
        this.displayLabel = displayLabel;
    }

    public String getDisplayLabel() {
        return displayLabel;
    }
}

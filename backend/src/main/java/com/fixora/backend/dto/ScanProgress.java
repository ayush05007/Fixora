package com.fixora.backend.dto;

import java.util.List;

public record ScanProgress(
        int totalCategories,
        int finishedCategories,
        int runningCategories
) {
    public ScanProgress {
        if (totalCategories < 1) {
            throw new IllegalArgumentException("totalCategories must be at least 1");
        }
        if (finishedCategories < 0) {
            throw new IllegalArgumentException("finishedCategories must not be negative");
        }
        if (runningCategories < 0) {
            throw new IllegalArgumentException("runningCategories must not be negative");
        }
        if (finishedCategories + runningCategories > totalCategories) {
            throw new IllegalArgumentException(
                    "finishedCategories + runningCategories must not exceed totalCategories"
            );
        }
    }

    public int getPercentComplete() {
        return (finishedCategories * 100) / totalCategories;
    }

    public static ScanProgress fromResults(List<ComponentDiagnosticResult> results) {
        if (results == null || results.isEmpty()) {
            throw new IllegalArgumentException("Results must not be null or empty");
        }
        int finished = 0;
        int running = 0;
        for (ComponentDiagnosticResult result : results) {
            if (result == null) {
                throw new IllegalArgumentException("Component diagnostic result must not be null");
            }
            if (result.status().isTerminal()) {
                finished++;
            } else if (result.status() == ComponentStatus.RUNNING) {
                running++;
            }
        }
        return new ScanProgress(results.size(), finished, running);
    }
}

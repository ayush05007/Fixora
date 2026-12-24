package com.fixora.backend.dto;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public record ScanResponse(
        UUID scanId,
        DiagnosticStatus status,
        ScanProgress progress,
        List<ComponentDiagnosticResult> results,
        Instant createdAt,
        Instant completedAt
) {
    public ScanResponse {
        Objects.requireNonNull(scanId, "scanId must not be null");
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(progress, "progress must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");

        if (results == null || results.isEmpty()) {
            throw new IllegalArgumentException("results must not be null or empty");
        }

        Set<DiagnosticComponent> seen = new HashSet<>();
        int finishedCount = 0;
        int runningCount = 0;

        for (ComponentDiagnosticResult result : results) {
            if (result == null) {
                throw new IllegalArgumentException("Component diagnostic result must not be null");
            }
            if (!seen.add(result.component())) {
                throw new IllegalArgumentException(
                        "Duplicate diagnostic result for component: " + result.component()
                );
            }
            if (result.status().isTerminal()) {
                finishedCount++;
            } else if (result.status() == ComponentStatus.RUNNING) {
                runningCount++;
            }
        }

        if (progress.totalCategories() != results.size()) {
            throw new IllegalArgumentException("progress.totalCategories must match results size");
        }
        if (progress.finishedCategories() != finishedCount) {
            throw new IllegalArgumentException(
                    "progress.finishedCategories must match number of terminal component results"
            );
        }
        if (progress.runningCategories() != runningCount) {
            throw new IllegalArgumentException(
                    "progress.runningCategories must match number of RUNNING component results"
            );
        }

        if (completedAt != null && completedAt.isBefore(createdAt)) {
            throw new IllegalArgumentException("completedAt must not be before createdAt");
        }

        boolean allTerminal = finishedCount == results.size();
        if (status.state() == ScanStatus.COMPLETED && !allTerminal) {
            throw new IllegalArgumentException(
                    "Scan cannot be COMPLETED while one or more components are not in a terminal state"
            );
        }

        results = List.copyOf(results);
    }

    public static ScanStatus resolveOverallStatus(List<ComponentDiagnosticResult> results) {
        if (results == null || results.isEmpty()) {
            throw new IllegalArgumentException("results must not be null or empty");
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
        if (finished == results.size()) {
            return ScanStatus.COMPLETED;
        }
        if (running > 0 || finished > 0) {
            return ScanStatus.RUNNING;
        }
        return ScanStatus.PENDING;
    }
}

package com.fixora.backend.service;

import com.fixora.backend.dto.ComponentDiagnosticResult;
import com.fixora.backend.dto.ComponentStatus;
import com.fixora.backend.dto.DiagnosticStatus;
import com.fixora.backend.dto.ScanProgress;
import com.fixora.backend.dto.ScanResponse;
import com.fixora.backend.dto.ScanStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

@Service
public class ActiveScanTracker {

    private ScanResponse currentScan;

    public synchronized Optional<ScanResponse> getCurrentScan() {
        return Optional.ofNullable(currentScan);
    }

    public synchronized Optional<ScanResponse> getScanById(UUID scanId) {
        Objects.requireNonNull(scanId, "scanId must not be null");
        if (currentScan == null || !scanId.equals(currentScan.scanId())) {
            return Optional.empty();
        }
        return Optional.of(currentScan);
    }

    public synchronized boolean hasActiveScan() {
        if (currentScan == null) {
            return false;
        }
        ScanStatus state = currentScan.status().state();
        return state == ScanStatus.PENDING || state == ScanStatus.RUNNING;
    }

    public synchronized void setActiveScan(ScanResponse scan) {
        Objects.requireNonNull(scan, "scan must not be null");
        this.currentScan = scan;
    }

    public synchronized Optional<ScanResponse> updateIfActive(
            UUID expectedScanId,
            UnaryOperator<ScanResponse> updater
    ) {
        Objects.requireNonNull(expectedScanId, "expectedScanId must not be null");
        Objects.requireNonNull(updater, "updater must not be null");

        if (!hasActiveScan() || !expectedScanId.equals(currentScan.scanId())) {
            return Optional.empty();
        }
        ScanResponse updated = updater.apply(currentScan);
        if (updated != null) {
            this.currentScan = updated;
        }
        return Optional.ofNullable(updated);
    }

    public synchronized void clear() {
        this.currentScan = null;
    }

    public synchronized Optional<ScanResponse> interruptActiveScan(Instant disconnectedAt) {
        Objects.requireNonNull(disconnectedAt, "disconnectedAt must not be null");

        if (currentScan == null) {
            return Optional.empty();
        }

        ScanStatus state = currentScan.status().state();
        if (state != ScanStatus.PENDING && state != ScanStatus.RUNNING) {
            return Optional.empty();
        }

        Instant interruptedAt = disconnectedAt.isBefore(currentScan.createdAt())
                ? currentScan.createdAt()
                : disconnectedAt;

        List<ComponentDiagnosticResult> updatedResults = new ArrayList<>(currentScan.results().size());
        for (ComponentDiagnosticResult result : currentScan.results()) {
            if (result.status().isTerminal()) {
                updatedResults.add(result);
            } else {
                Instant completedAt = (result.startedAt() != null && interruptedAt.isBefore(result.startedAt()))
                        ? result.startedAt()
                        : interruptedAt;
                updatedResults.add(new ComponentDiagnosticResult(
                        result.component(),
                        ComponentStatus.FAILED,
                        ComponentStatus.FAILED.getDisplayLabel(),
                        null,
                        List.of(),
                        result.startedAt(),
                        completedAt,
                        null
                ));
            }
        }

        ScanProgress progress = ScanProgress.fromResults(updatedResults);
        DiagnosticStatus status = new DiagnosticStatus(
                ScanStatus.INTERRUPTED,
                ScanStatus.INTERRUPTED.getDisplayLabel(),
                interruptedAt
        );

        ScanResponse interruptedScan = new ScanResponse(
                currentScan.scanId(),
                status,
                progress,
                updatedResults,
                currentScan.createdAt(),
                interruptedAt
        );

        this.currentScan = interruptedScan;
        return Optional.of(interruptedScan);
    }
}

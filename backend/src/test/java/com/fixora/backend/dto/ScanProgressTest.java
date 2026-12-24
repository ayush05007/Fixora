package com.fixora.backend.dto;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ScanProgressTest {

    @Test
    void calculatesPercentCompleteAccurately() {
        assertEquals(0, new ScanProgress(6, 0, 0).getPercentComplete());
        assertEquals(16, new ScanProgress(6, 1, 2).getPercentComplete());
        assertEquals(50, new ScanProgress(6, 3, 1).getPercentComplete());
        assertEquals(83, new ScanProgress(6, 5, 1).getPercentComplete());
        assertEquals(100, new ScanProgress(6, 6, 0).getPercentComplete());
    }

    @Test
    void fromResultsCountsCompletedFailedAndNotSupportedAsFinished() {
        Instant t1 = Instant.parse("2026-12-24T10:00:00Z");
        Instant t2 = Instant.parse("2026-12-24T10:00:05Z");

        List<ComponentDiagnosticResult> results = List.of(
                new ComponentDiagnosticResult(DiagnosticComponent.CPU, ComponentStatus.COMPLETED, "Checked", null, List.of(), t1, t2, null),
                ComponentDiagnosticResult.failed(DiagnosticComponent.GPU, "Access denied", t1, t2),
                ComponentDiagnosticResult.notSupported(DiagnosticComponent.BATTERY, t1, t2),
                new ComponentDiagnosticResult(DiagnosticComponent.RAM, ComponentStatus.RUNNING, null, null, List.of(), t1, null, null),
                ComponentDiagnosticResult.pending(DiagnosticComponent.STORAGE),
                ComponentDiagnosticResult.pending(DiagnosticComponent.WINDOWS_HEALTH)
        );

        ScanProgress progress = ScanProgress.fromResults(results);

        assertEquals(6, progress.totalCategories());
        assertEquals(3, progress.finishedCategories());
        assertEquals(1, progress.runningCategories());
        assertEquals(50, progress.getPercentComplete());
    }

    @Test
    void rejectsInvalidProgressCounts() {
        assertThrows(IllegalArgumentException.class, () -> new ScanProgress(0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new ScanProgress(6, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> new ScanProgress(6, 0, -1));
        assertThrows(IllegalArgumentException.class, () -> new ScanProgress(6, 4, 3));
    }
}

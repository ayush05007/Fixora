package com.fixora.backend.service;

import com.fixora.backend.dto.ComponentDiagnosticResult;
import com.fixora.backend.dto.ComponentStatus;
import com.fixora.backend.dto.DiagnosticComponent;
import com.fixora.backend.dto.DiagnosticStatus;
import com.fixora.backend.dto.ScanProgress;
import com.fixora.backend.dto.ScanResponse;
import com.fixora.backend.dto.ScanStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActiveScanTrackerTest {

    private static final Instant CREATED = Instant.parse("2026-12-24T10:00:00Z");
    private static final Instant DISCONNECTED = Instant.parse("2026-12-24T10:00:30Z");

    @Test
    void interruptWhenNoActiveScanReturnsEmpty() {
        ActiveScanTracker tracker = new ActiveScanTracker();
        assertTrue(tracker.interruptActiveScan(DISCONNECTED).isEmpty());
    }

    @Test
    void interruptPreservesTerminalResultsAndMarksUnfinishedAsFailedWithoutTechnicalDetails() {
        ActiveScanTracker tracker = new ActiveScanTracker();

        Map<String, Object> cpuCharacteristics = Map.of("cores", 8);
        List<ComponentDiagnosticResult> results = List.of(
                new ComponentDiagnosticResult(
                        DiagnosticComponent.CPU,
                        ComponentStatus.COMPLETED,
                        "Completed",
                        cpuCharacteristics,
                        List.of("Observed reading"),
                        CREATED,
                        CREATED.plusSeconds(5),
                        null
                ),
                ComponentDiagnosticResult.notSupported(DiagnosticComponent.BATTERY, CREATED, CREATED.plusSeconds(2)),
                ComponentDiagnosticResult.failed(DiagnosticComponent.GPU, null, CREATED, CREATED.plusSeconds(3)),
                new ComponentDiagnosticResult(DiagnosticComponent.RAM, ComponentStatus.RUNNING, null, null, List.of(), CREATED.plusSeconds(4), null, null),
                ComponentDiagnosticResult.pending(DiagnosticComponent.STORAGE)
        );

        ScanResponse active = new ScanResponse(
                UUID.randomUUID(),
                new DiagnosticStatus(ScanStatus.RUNNING, "Running", CREATED.plusSeconds(5)),
                ScanProgress.fromResults(results),
                results,
                CREATED,
                null
        );
        tracker.setActiveScan(active);

        Optional<ScanResponse> interruptedOpt = tracker.interruptActiveScan(DISCONNECTED);
        assertTrue(interruptedOpt.isPresent());

        ScanResponse interrupted = interruptedOpt.get();
        assertEquals(ScanStatus.INTERRUPTED, interrupted.status().state());
        assertEquals("Interrupted", interrupted.status().message());
        assertEquals(DISCONNECTED, interrupted.completedAt());
        assertEquals(5, interrupted.progress().totalCategories());
        assertEquals(5, interrupted.progress().finishedCategories());
        assertEquals(0, interrupted.progress().runningCategories());
        assertEquals(100, interrupted.progress().getPercentComplete());

        // Preserved terminal results
        assertEquals(ComponentStatus.COMPLETED, interrupted.results().get(0).status());
        assertEquals(cpuCharacteristics, interrupted.results().get(0).characteristics());
        assertEquals(ComponentStatus.NOT_SUPPORTED, interrupted.results().get(1).status());
        assertEquals("Not supported on this device", interrupted.results().get(1).summary());
        assertEquals(ComponentStatus.FAILED, interrupted.results().get(2).status());

        // Previously unfinished results marked FAILED with concise label and no characteristics/technical details
        ComponentDiagnosticResult ramResult = interrupted.results().get(3);
        assertEquals(ComponentStatus.FAILED, ramResult.status());
        assertEquals("Failed", ramResult.summary());
        assertNull(ramResult.characteristics());
        assertNull(ramResult.errorMessage());
        assertEquals(DISCONNECTED, ramResult.completedAt());

        ComponentDiagnosticResult storageResult = interrupted.results().get(4);
        assertEquals(ComponentStatus.FAILED, storageResult.status());
        assertEquals("Failed", storageResult.summary());
        assertNull(storageResult.characteristics());
        assertNull(storageResult.errorMessage());
        assertEquals(DISCONNECTED, storageResult.completedAt());

        // Calling interrupt again is a safe no-op
        assertTrue(tracker.interruptActiveScan(DISCONNECTED.plusSeconds(10)).isEmpty());
    }

    @Test
    void doesNotAlterAlreadyCompletedScan() {
        ActiveScanTracker tracker = new ActiveScanTracker();

        List<ComponentDiagnosticResult> results = List.of(
                new ComponentDiagnosticResult(DiagnosticComponent.CPU, ComponentStatus.COMPLETED, "Completed", null, List.of(), CREATED, CREATED.plusSeconds(2), null)
        );
        ScanResponse completed = new ScanResponse(
                UUID.randomUUID(),
                new DiagnosticStatus(ScanStatus.COMPLETED, "Completed", CREATED.plusSeconds(2)),
                ScanProgress.fromResults(results),
                results,
                CREATED,
                CREATED.plusSeconds(2)
        );
        tracker.setActiveScan(completed);

        assertTrue(tracker.interruptActiveScan(DISCONNECTED).isEmpty());
        assertEquals(ScanStatus.COMPLETED, tracker.getCurrentScan().orElseThrow().status().state());
    }
}

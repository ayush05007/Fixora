package com.fixora.backend.dto;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ScanResponseTest {

    private static final Instant CREATED = Instant.parse("2026-12-24T10:00:00Z");
    private static final Instant FINISHED = Instant.parse("2026-12-24T10:01:00Z");

    @Test
    void overallStatusIsCompletedWhenAllComponentsAreTerminalIncludingFailedAndNotSupported() {
        List<ComponentDiagnosticResult> results = List.of(
                new ComponentDiagnosticResult(DiagnosticComponent.CPU, ComponentStatus.COMPLETED, "OK", null, List.of(), CREATED, FINISHED, null),
                ComponentDiagnosticResult.failed(DiagnosticComponent.GPU, "Timeout", CREATED, FINISHED),
                ComponentDiagnosticResult.notSupported(DiagnosticComponent.BATTERY, CREATED, FINISHED)
        );

        assertEquals(ScanStatus.COMPLETED, ScanResponse.resolveOverallStatus(results));

        ScanProgress progress = ScanProgress.fromResults(results);
        DiagnosticStatus status = new DiagnosticStatus(ScanStatus.COMPLETED, "Scan finished", FINISHED);

        ScanResponse response = new ScanResponse(UUID.randomUUID(), status, progress, results, CREATED, FINISHED);

        assertEquals(100, response.progress().getPercentComplete());
        assertEquals(ScanStatus.COMPLETED, response.status().state());
    }

    @Test
    void resolveOverallStatusReturnsPendingOrRunningAppropriately() {
        List<ComponentDiagnosticResult> allPending = List.of(
                ComponentDiagnosticResult.pending(DiagnosticComponent.CPU),
                ComponentDiagnosticResult.pending(DiagnosticComponent.RAM)
        );
        assertEquals(ScanStatus.PENDING, ScanResponse.resolveOverallStatus(allPending));

        List<ComponentDiagnosticResult> mixed = List.of(
                ComponentDiagnosticResult.failed(DiagnosticComponent.CPU, "Error", CREATED, FINISHED),
                ComponentDiagnosticResult.pending(DiagnosticComponent.RAM)
        );
        assertEquals(ScanStatus.RUNNING, ScanResponse.resolveOverallStatus(mixed));
    }

    @Test
    void rejectsCompletedScanWhenAnyComponentIsNotTerminal() {
        List<ComponentDiagnosticResult> results = List.of(
                ComponentDiagnosticResult.failed(DiagnosticComponent.CPU, "Error", CREATED, FINISHED),
                ComponentDiagnosticResult.pending(DiagnosticComponent.RAM)
        );
        ScanProgress progress = ScanProgress.fromResults(results);
        DiagnosticStatus status = new DiagnosticStatus(ScanStatus.COMPLETED, "Premature", FINISHED);

        assertThrows(IllegalArgumentException.class,
                () -> new ScanResponse(UUID.randomUUID(), status, progress, results, CREATED, FINISHED));
    }

    @Test
    void allowsOverallFailedStatusWhenScanOperationItselfFails() {
        List<ComponentDiagnosticResult> results = List.of(
                ComponentDiagnosticResult.pending(DiagnosticComponent.CPU),
                ComponentDiagnosticResult.pending(DiagnosticComponent.RAM)
        );
        ScanProgress progress = ScanProgress.fromResults(results);
        DiagnosticStatus status = new DiagnosticStatus(ScanStatus.FAILED, "Agent disconnected", FINISHED);

        ScanResponse response = new ScanResponse(UUID.randomUUID(), status, progress, results, CREATED, FINISHED);

        assertEquals(ScanStatus.FAILED, response.status().state());
        assertEquals(0, response.progress().finishedCategories());
    }

    @Test
    void rejectsDuplicateComponentsProgressMismatchAndInvertedTimestamps() {
        List<ComponentDiagnosticResult> duplicates = List.of(
                ComponentDiagnosticResult.pending(DiagnosticComponent.CPU),
                ComponentDiagnosticResult.pending(DiagnosticComponent.CPU)
        );
        DiagnosticStatus pending = new DiagnosticStatus(ScanStatus.PENDING, "Waiting", CREATED);

        assertThrows(IllegalArgumentException.class, () -> new ScanResponse(
                UUID.randomUUID(), pending, new ScanProgress(2, 0, 0), duplicates, CREATED, null
        ));

        List<ComponentDiagnosticResult> single = List.of(
                ComponentDiagnosticResult.pending(DiagnosticComponent.CPU)
        );
        assertThrows(IllegalArgumentException.class, () -> new ScanResponse(
                UUID.randomUUID(), pending, new ScanProgress(2, 0, 0), single, CREATED, null
        ));
        assertThrows(IllegalArgumentException.class, () -> new ScanResponse(
                UUID.randomUUID(), pending, new ScanProgress(1, 1, 0), single, CREATED, null
        ));
        assertThrows(IllegalArgumentException.class, () -> new ScanResponse(
                UUID.randomUUID(), pending, new ScanProgress(1, 0, 1), single, CREATED, null
        ));
        assertThrows(IllegalArgumentException.class, () -> new ScanResponse(
                UUID.randomUUID(), pending, new ScanProgress(1, 0, 0), single, FINISHED, CREATED
        ));
    }

    @Test
    void resultsListIsDefensivelyCopiedAndImmutable() {
        List<ComponentDiagnosticResult> mutable = new ArrayList<>();
        mutable.add(ComponentDiagnosticResult.pending(DiagnosticComponent.STORAGE));

        ScanResponse response = new ScanResponse(
                UUID.randomUUID(),
                new DiagnosticStatus(ScanStatus.PENDING, "Waiting", CREATED),
                new ScanProgress(1, 0, 0),
                mutable,
                CREATED,
                null
        );

        mutable.add(ComponentDiagnosticResult.pending(DiagnosticComponent.GPU));

        assertEquals(1, response.results().size());
        assertThrows(UnsupportedOperationException.class,
                () -> response.results().add(ComponentDiagnosticResult.pending(DiagnosticComponent.RAM)));
    }
}

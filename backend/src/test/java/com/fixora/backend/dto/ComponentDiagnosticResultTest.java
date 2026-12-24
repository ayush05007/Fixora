package com.fixora.backend.dto;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ComponentDiagnosticResultTest {

    private static final Instant START = Instant.parse("2026-12-24T10:00:00Z");
    private static final Instant END = Instant.parse("2026-12-24T10:00:10Z");

    @Test
    void pendingResultKeepsCharacteristicsNull() {
        ComponentDiagnosticResult result = ComponentDiagnosticResult.pending(DiagnosticComponent.CPU);

        assertEquals(ComponentStatus.PENDING, result.status());
        assertNull(result.characteristics());
        assertEquals(List.of(), result.evidence());
    }

    @Test
    void notSupportedResultSetsStandardMessageAndNullCharacteristics() {
        ComponentDiagnosticResult result = ComponentDiagnosticResult.notSupported(
                DiagnosticComponent.BATTERY,
                START,
                END
        );

        assertEquals(ComponentStatus.NOT_SUPPORTED, result.status());
        assertEquals("Not supported on this device", result.summary());
        assertNull(result.characteristics());
    }

    @Test
    void notSupportedResultPopulatesDefaultMessageWhenSummaryBlank() {
        ComponentDiagnosticResult result = new ComponentDiagnosticResult(
                DiagnosticComponent.BATTERY,
                ComponentStatus.NOT_SUPPORTED,
                "   ",
                null,
                null,
                START,
                END,
                null
        );

        assertEquals("Not supported on this device", result.summary());
        assertEquals(List.of(), result.evidence());
    }

    @Test
    void failedAndNotSupportedRejectNonNullCharacteristics() {
        Map<String, Object> sample = Map.of("temperatureC", 45);

        assertThrows(IllegalArgumentException.class, () -> new ComponentDiagnosticResult(
                DiagnosticComponent.GPU,
                ComponentStatus.FAILED,
                "Failed",
                sample,
                List.of(),
                START,
                END,
                "Driver error"
        ));

        assertThrows(IllegalArgumentException.class, () -> new ComponentDiagnosticResult(
                DiagnosticComponent.BATTERY,
                ComponentStatus.NOT_SUPPORTED,
                "Not supported on this device",
                sample,
                List.of(),
                START,
                END,
                null
        ));
    }

    @Test
    void defensiveCopiesProtectCharacteristicsAndEvidence() {
        Map<String, Object> mutableCharacteristics = new LinkedHashMap<>();
        mutableCharacteristics.put("cores", 8);
        List<String> mutableEvidence = new ArrayList<>();
        mutableEvidence.add("Observed reading");

        ComponentDiagnosticResult result = new ComponentDiagnosticResult(
                DiagnosticComponent.CPU,
                ComponentStatus.COMPLETED,
                "Completed",
                mutableCharacteristics,
                mutableEvidence,
                START,
                END,
                null
        );

        mutableCharacteristics.put("threads", 16);
        mutableEvidence.add("Extra");

        assertEquals(1, result.characteristics().size());
        assertEquals(1, result.evidence().size());
        assertThrows(UnsupportedOperationException.class,
                () -> result.characteristics().put("extra", 1));
        assertThrows(UnsupportedOperationException.class,
                () -> result.evidence().add("Extra"));
    }

    @Test
    void rejectsNullRequiredFieldsAndInvertedTimestamps() {
        assertThrows(NullPointerException.class, () -> new ComponentDiagnosticResult(
                null, ComponentStatus.PENDING, null, null, List.of(), null, null, null
        ));
        assertThrows(NullPointerException.class, () -> new ComponentDiagnosticResult(
                DiagnosticComponent.RAM, null, null, null, List.of(), null, null, null
        ));
        assertThrows(IllegalArgumentException.class, () -> new ComponentDiagnosticResult(
                DiagnosticComponent.RAM, ComponentStatus.COMPLETED, null, null, List.of(), END, START, null
        ));
    }
}

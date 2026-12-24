package com.fixora.backend.dto;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScanRequestTest {

    @Test
    void comprehensiveFactoryIncludesAllSixCategories() {
        ScanRequest request = ScanRequest.comprehensive();

        assertTrue(request.isComprehensive());
        assertEquals(6, request.components().size());
        assertEquals(List.of(
                DiagnosticComponent.CPU,
                DiagnosticComponent.RAM,
                DiagnosticComponent.STORAGE,
                DiagnosticComponent.GPU,
                DiagnosticComponent.BATTERY,
                DiagnosticComponent.WINDOWS_HEALTH
        ), request.components());
    }

    @Test
    void singleComponentRequestIsValidAndNotComprehensive() {
        ScanRequest request = new ScanRequest(List.of(DiagnosticComponent.CPU));

        assertFalse(request.isComprehensive());
        assertEquals(List.of(DiagnosticComponent.CPU), request.components());
    }

    @Test
    void componentsListIsDefensivelyCopiedAndImmutable() {
        List<DiagnosticComponent> mutable = new ArrayList<>();
        mutable.add(DiagnosticComponent.RAM);

        ScanRequest request = new ScanRequest(mutable);
        mutable.add(DiagnosticComponent.GPU);

        assertEquals(List.of(DiagnosticComponent.RAM), request.components());
        assertThrows(UnsupportedOperationException.class,
                () -> request.components().add(DiagnosticComponent.STORAGE));
    }

    @Test
    void rejectsNullEmptyNullElementAndDuplicateComponents() {
        assertThrows(IllegalArgumentException.class, () -> new ScanRequest(null));
        assertThrows(IllegalArgumentException.class, () -> new ScanRequest(List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new ScanRequest(Arrays.asList(DiagnosticComponent.CPU, null)));
        assertThrows(IllegalArgumentException.class,
                () -> new ScanRequest(List.of(DiagnosticComponent.CPU, DiagnosticComponent.CPU)));
    }
}

package com.fixora.backend.dto;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentMessageEnvelopeTest {

    private static final Instant NOW = Instant.parse("2026-12-26T12:00:00Z");

    @Test
    void reservedCommandsAreRecognisedButNotSupported() {
        for (AgentMessageType reserved : List.of(
                AgentMessageType.RECHECK_COMPONENT,
                AgentMessageType.RUN_ADVANCED_DIAGNOSTIC,
                AgentMessageType.VERIFY_FIX
        )) {
            assertTrue(reserved.isReserved());
            assertFalse(reserved.isSupported());
            assertThrows(IllegalArgumentException.class, () -> new AgentMessageEnvelope(
                    reserved,
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    NOW,
                    new StartScanPayload(List.of(DiagnosticComponent.CPU))
            ));
        }
    }

    @Test
    void rejectsTypePayloadMismatchAndNullFields() {
        StartScanPayload startPayload = new StartScanPayload(List.of(DiagnosticComponent.CPU));

        assertThrows(IllegalArgumentException.class, () -> new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_STARTED,
                UUID.randomUUID(),
                UUID.randomUUID(),
                NOW,
                startPayload
        ));

        assertThrows(NullPointerException.class, () -> new AgentMessageEnvelope(
                null, UUID.randomUUID(), UUID.randomUUID(), NOW, startPayload
        ));
        assertThrows(NullPointerException.class, () -> new AgentMessageEnvelope(
                AgentMessageType.START_SCAN, null, UUID.randomUUID(), NOW, startPayload
        ));
        assertThrows(NullPointerException.class, () -> new AgentMessageEnvelope(
                AgentMessageType.START_SCAN, UUID.randomUUID(), null, NOW, startPayload
        ));
        assertThrows(NullPointerException.class, () -> new AgentMessageEnvelope(
                AgentMessageType.START_SCAN, UUID.randomUUID(), UUID.randomUUID(), null, startPayload
        ));
        assertThrows(NullPointerException.class, () -> new AgentMessageEnvelope(
                AgentMessageType.START_SCAN, UUID.randomUUID(), UUID.randomUUID(), NOW, null
        ));
    }

    @Test
    void payloadInvariantsPreserveConciseLabelsAndImmutability() {
        ComponentFailedPayload failed = new ComponentFailedPayload(DiagnosticComponent.GPU, "  ", NOW);
        assertEquals("Failed", failed.summary());

        ComponentNotSupportedPayload notSupported = new ComponentNotSupportedPayload(
                DiagnosticComponent.BATTERY, null, NOW
        );
        assertEquals("Not supported on this device", notSupported.summary());

        Map<String, Object> mutableChars = new LinkedHashMap<>();
        mutableChars.put("cores", 8);
        List<String> mutableEvidence = new ArrayList<>();
        mutableEvidence.add("Observed reading");

        ComponentCompletedPayload completed = new ComponentCompletedPayload(
                DiagnosticComponent.CPU, null, mutableChars, mutableEvidence, NOW
        );
        mutableChars.put("threads", 16);
        mutableEvidence.add("Extra");

        assertEquals("Completed", completed.summary());
        assertEquals(1, completed.characteristics().size());
        assertEquals(1, completed.evidence().size());
        assertThrows(UnsupportedOperationException.class, () -> completed.characteristics().put("x", 1));
        assertThrows(UnsupportedOperationException.class, () -> completed.evidence().add("y"));

        ComponentCompletedPayload withoutChars = new ComponentCompletedPayload(
                DiagnosticComponent.RAM, "Completed", null, null, NOW
        );
        assertNull(withoutChars.characteristics());
        assertEquals(List.of(), withoutChars.evidence());
    }

    @Test
    void progressPayloadValidatesBounds() {
        assertThrows(IllegalArgumentException.class,
                () -> new ComponentProgressPayload(DiagnosticComponent.STORAGE, -1, null));
        assertThrows(IllegalArgumentException.class,
                () -> new ComponentProgressPayload(DiagnosticComponent.STORAGE, 101, null));
        assertThrows(IllegalArgumentException.class,
                () -> new ComponentProgressPayload(DiagnosticComponent.STORAGE, 50, "x".repeat(501)));
    }
}

package com.fixora.backend.service;

import com.fixora.backend.dto.AgentMessageEnvelope;
import com.fixora.backend.dto.AgentMessageType;
import com.fixora.backend.dto.ComponentCompletedPayload;
import com.fixora.backend.dto.ComponentFailedPayload;
import com.fixora.backend.dto.ComponentNotSupportedPayload;
import com.fixora.backend.dto.ComponentStartedPayload;
import com.fixora.backend.dto.ComponentStatus;
import com.fixora.backend.dto.DiagnosticComponent;
import com.fixora.backend.dto.ScanRequest;
import com.fixora.backend.dto.ScanResponse;
import com.fixora.backend.dto.ScanStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RamCharacteristicsValidatorTest {

    @Test
    void acceptsValidAndPartialUnsupportedRamMetrics() {
        Map<String, Object> valid = new LinkedHashMap<>();
        valid.put("totalMemoryBytes", 16_000_000_000L);
        valid.put("usedMemoryBytes", 6_000_000_000L);
        valid.put("availableMemoryBytes", 10_000_000_000L);
        valid.put("memoryUsagePercent", 37.5);
        RamCharacteristicsValidator.validate(valid);

        Map<String, Object> partial = new LinkedHashMap<>();
        partial.put("totalMemoryBytes", 16_000_000_000L);
        partial.put("usedMemoryBytes", null);
        partial.put("availableMemoryBytes", null);
        partial.put("memoryUsagePercent", null);
        RamCharacteristicsValidator.validate(partial);
    }

    @Test
    void rejectsInvalidAndInconsistentRamValues() {
        assertThrows(InvalidAgentMessageException.class,
                () -> RamCharacteristicsValidator.validate(Map.of("totalMemoryBytes", 0L)));
        assertThrows(InvalidAgentMessageException.class,
                () -> RamCharacteristicsValidator.validate(Map.of("usedMemoryBytes", -1L)));
        assertThrows(InvalidAgentMessageException.class,
                () -> RamCharacteristicsValidator.validate(Map.of("availableMemoryBytes", -5L)));
        assertThrows(InvalidAgentMessageException.class,
                () -> RamCharacteristicsValidator.validate(Map.of(
                        "totalMemoryBytes", 1000L, "usedMemoryBytes", 1200L)));
        assertThrows(InvalidAgentMessageException.class,
                () -> RamCharacteristicsValidator.validate(Map.of(
                        "totalMemoryBytes", 1000L, "availableMemoryBytes", 1200L)));
        assertThrows(InvalidAgentMessageException.class,
                () -> RamCharacteristicsValidator.validate(Map.of(
                        "totalMemoryBytes", 1000L, "usedMemoryBytes", 300L, "availableMemoryBytes", 300L)));
        assertThrows(InvalidAgentMessageException.class,
                () -> RamCharacteristicsValidator.validate(Map.of("memoryUsagePercent", 105.0)));
        assertThrows(InvalidAgentMessageException.class,
                () -> RamCharacteristicsValidator.validate(Map.of(
                        "totalMemoryBytes", 1000L, "usedMemoryBytes", 500L, "availableMemoryBytes", 500L, "memoryUsagePercent", 90.0)));
    }

    @Test
    void dispatcherStoresValidRamResultsAndRejectsInvalidRamPayload() {
        ActiveScanTracker tracker = new ActiveScanTracker();
        AgentConnectionService connectionService = new AgentConnectionService(tracker);
        AgentMessageDispatcher dispatcher = new AgentMessageDispatcher(
                connectionService,
                tracker,
                new MessageDeduplicationTracker(),
                new AgentMessageCodec(),
                (sessionId, rawJson) -> {
                }
        );

        connectionService.markConnected("session-1");
        ScanResponse initial = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.RAM)));
        UUID scanId = initial.scanId();
        Instant now = Instant.now();

        assertThrows(InvalidAgentMessageException.class, () -> dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_COMPLETED,
                UUID.randomUUID(),
                scanId,
                now,
                new ComponentCompletedPayload(
                        DiagnosticComponent.RAM,
                        "Completed",
                        Map.of("totalMemoryBytes", 1000L, "usedMemoryBytes", 1500L),
                        List.of(),
                        now
                )
        )));
        assertEquals(ScanStatus.PENDING, tracker.getCurrentScan().orElseThrow().status().state());

        Map<String, Object> validWithUnsupported = new LinkedHashMap<>();
        validWithUnsupported.put("totalMemoryBytes", 16_000_000_000L);
        validWithUnsupported.put("usedMemoryBytes", 8_000_000_000L);
        validWithUnsupported.put("availableMemoryBytes", 8_000_000_000L);
        validWithUnsupported.put("memoryUsagePercent", 50.0);

        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_COMPLETED,
                UUID.randomUUID(),
                scanId,
                now.plusSeconds(1),
                new ComponentCompletedPayload(
                        DiagnosticComponent.RAM,
                        "Completed",
                        validWithUnsupported,
                        List.of("Total RAM: 14.90 GB"),
                        now.plusSeconds(1)
                )
        ));

        ScanResponse completed = tracker.getCurrentScan().orElseThrow();
        assertEquals(ScanStatus.COMPLETED, completed.status().state());
        assertEquals(ComponentStatus.COMPLETED, completed.results().get(0).status());
        assertEquals(50.0, completed.results().get(0).characteristics().get("memoryUsagePercent"));
    }

    @Test
    void handlesStartedFailedAndNotSupportedRamLifecycle() {
        ActiveScanTracker tracker = new ActiveScanTracker();
        AgentConnectionService connectionService = new AgentConnectionService(tracker);
        AgentMessageDispatcher dispatcher = new AgentMessageDispatcher(
                connectionService,
                tracker,
                new MessageDeduplicationTracker(),
                new AgentMessageCodec(),
                (sessionId, rawJson) -> {
                }
        );

        connectionService.markConnected("session-1");
        ScanResponse initial = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.RAM)));
        UUID scanId = initial.scanId();
        Instant now = Instant.now();

        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_STARTED,
                UUID.randomUUID(),
                scanId,
                now,
                new ComponentStartedPayload(DiagnosticComponent.RAM, now)
        ));
        assertEquals(ScanStatus.RUNNING, tracker.getCurrentScan().orElseThrow().status().state());
        assertEquals(ComponentStatus.RUNNING, tracker.getCurrentScan().orElseThrow().results().get(0).status());

        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_FAILED,
                UUID.randomUUID(),
                scanId,
                now.plusSeconds(1),
                new ComponentFailedPayload(DiagnosticComponent.RAM, "Failed", now.plusSeconds(1))
        ));
        ScanResponse failedScan = tracker.getCurrentScan().orElseThrow();
        assertEquals(ScanStatus.COMPLETED, failedScan.status().state());
        assertEquals(ComponentStatus.FAILED, failedScan.results().get(0).status());
        assertNull(failedScan.results().get(0).characteristics());

        tracker.clear();
        ScanResponse second = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.RAM)));
        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_NOT_SUPPORTED,
                UUID.randomUUID(),
                second.scanId(),
                now.plusSeconds(2),
                new ComponentNotSupportedPayload(DiagnosticComponent.RAM, "Not supported on this device", now.plusSeconds(2))
        ));
        ScanResponse unsupportedScan = tracker.getCurrentScan().orElseThrow();
        assertEquals(ScanStatus.COMPLETED, unsupportedScan.status().state());
        assertEquals(ComponentStatus.NOT_SUPPORTED, unsupportedScan.results().get(0).status());
        assertEquals("Not supported on this device", unsupportedScan.results().get(0).summary());
        assertNull(unsupportedScan.results().get(0).characteristics());
    }
}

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

class GpuCharacteristicsValidatorTest {

    @Test
    void acceptsValidAndPartialUnsupportedGpuMetrics() {
        Map<String, Object> valid = new LinkedHashMap<>();
        valid.put("gpuName", "NVIDIA GeForce RTX 3060");
        valid.put("manufacturer", "NVIDIA");
        valid.put("gpuUtilizationPercent", 15.0);
        valid.put("dedicatedMemoryBytes", 6_442_450_944L);
        valid.put("sharedMemoryBytes", 8_589_934_592L);
        GpuCharacteristicsValidator.validate(valid);

        Map<String, Object> partial = new LinkedHashMap<>();
        partial.put("gpuName", "Intel Iris Xe");
        partial.put("manufacturer", "Intel");
        partial.put("gpuUtilizationPercent", null);
        partial.put("dedicatedMemoryBytes", 134_217_728L);
        partial.put("sharedMemoryBytes", null);
        GpuCharacteristicsValidator.validate(partial);
    }

    @Test
    void rejectsInvalidGpuValues() {
        assertThrows(InvalidAgentMessageException.class,
                () -> GpuCharacteristicsValidator.validate(Map.of("gpuName", "   ")));
        assertThrows(InvalidAgentMessageException.class,
                () -> GpuCharacteristicsValidator.validate(Map.of("manufacturer", "   ")));
        assertThrows(InvalidAgentMessageException.class,
                () -> GpuCharacteristicsValidator.validate(Map.of("gpuUtilizationPercent", -0.1)));
        assertThrows(InvalidAgentMessageException.class,
                () -> GpuCharacteristicsValidator.validate(Map.of("gpuUtilizationPercent", 100.1)));
        assertThrows(InvalidAgentMessageException.class,
                () -> GpuCharacteristicsValidator.validate(Map.of("gpuUtilizationPercent", Double.NaN)));
        assertThrows(InvalidAgentMessageException.class,
                () -> GpuCharacteristicsValidator.validate(Map.of("dedicatedMemoryBytes", -1L)));
        assertThrows(InvalidAgentMessageException.class,
                () -> GpuCharacteristicsValidator.validate(Map.of("sharedMemoryBytes", -1L)));
        assertThrows(InvalidAgentMessageException.class,
                () -> GpuCharacteristicsValidator.validate(Map.of("dedicatedMemoryBytes", 1.5)));
    }

    @Test
    void dispatcherValidatesStoresAndHandlesGpuLifecycle() {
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
        ScanResponse initial = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.GPU)));
        UUID scanId = initial.scanId();
        Instant now = Instant.now();

        // Reject invalid GPU payload
        assertThrows(InvalidAgentMessageException.class, () -> dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_COMPLETED,
                UUID.randomUUID(),
                scanId,
                now,
                new ComponentCompletedPayload(
                        DiagnosticComponent.GPU,
                        "Completed",
                        Map.of("gpuUtilizationPercent", 150.0),
                        List.of(),
                        now
                )
        )));
        assertEquals(ScanStatus.PENDING, tracker.getCurrentScan().orElseThrow().status().state());

        // Valid STARTED -> COMPLETED with unsupported fields as null
        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_STARTED,
                UUID.randomUUID(),
                scanId,
                now,
                new ComponentStartedPayload(DiagnosticComponent.GPU, now)
        ));
        assertEquals(ScanStatus.RUNNING, tracker.getCurrentScan().orElseThrow().status().state());

        Map<String, Object> validPartial = new LinkedHashMap<>();
        validPartial.put("gpuName", "Intel UHD Graphics");
        validPartial.put("manufacturer", "Intel");
        validPartial.put("gpuUtilizationPercent", null);
        validPartial.put("dedicatedMemoryBytes", 134_217_728L);
        validPartial.put("sharedMemoryBytes", null);

        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_COMPLETED,
                UUID.randomUUID(),
                scanId,
                now.plusSeconds(1),
                new ComponentCompletedPayload(
                        DiagnosticComponent.GPU,
                        "Completed",
                        validPartial,
                        List.of("GPU: Intel UHD Graphics"),
                        now.plusSeconds(1)
                )
        ));

        ScanResponse completed = tracker.getCurrentScan().orElseThrow();
        assertEquals(ScanStatus.COMPLETED, completed.status().state());
        assertEquals(ComponentStatus.COMPLETED, completed.results().get(0).status());
        assertEquals("Intel UHD Graphics", completed.results().get(0).characteristics().get("gpuName"));
        assertNull(completed.results().get(0).characteristics().get("gpuUtilizationPercent"));

        // FAILED and NOT_SUPPORTED GPU lifecycle
        tracker.clear();
        ScanResponse second = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.GPU)));
        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_FAILED,
                UUID.randomUUID(),
                second.scanId(),
                now.plusSeconds(2),
                new ComponentFailedPayload(DiagnosticComponent.GPU, "Failed", now.plusSeconds(2))
        ));
        assertEquals(ComponentStatus.FAILED, tracker.getCurrentScan().orElseThrow().results().get(0).status());

        tracker.clear();
        ScanResponse third = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.GPU)));
        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_NOT_SUPPORTED,
                UUID.randomUUID(),
                third.scanId(),
                now.plusSeconds(3),
                new ComponentNotSupportedPayload(DiagnosticComponent.GPU, "Not supported on this device", now.plusSeconds(3))
        ));
        ScanResponse unsupported = tracker.getCurrentScan().orElseThrow();
        assertEquals(ComponentStatus.NOT_SUPPORTED, unsupported.results().get(0).status());
        assertEquals("Not supported on this device", unsupported.results().get(0).summary());
    }
}

package com.fixora.backend.service;

import com.fixora.backend.dto.AgentMessageEnvelope;
import com.fixora.backend.dto.AgentMessageType;
import com.fixora.backend.dto.ComponentCompletedPayload;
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

class CpuCharacteristicsValidatorTest {

    @Test
    void acceptsValidCpuMetricsAndExplicitNullUnsupportedFields() {
        Map<String, Object> valid = new LinkedHashMap<>();
        valid.put("processorName", "AMD Ryzen 7 5800H");
        valid.put("cpuUtilizationPercent", 24.5);
        valid.put("physicalCores", 8);
        valid.put("logicalProcessors", 16);
        CpuCharacteristicsValidator.validate(valid);

        Map<String, Object> partial = new LinkedHashMap<>();
        partial.put("processorName", "Test CPU");
        partial.put("cpuUtilizationPercent", null);
        partial.put("physicalCores", 4);
        partial.put("logicalProcessors", null);
        CpuCharacteristicsValidator.validate(partial);
    }

    @Test
    void rejectsInvalidCpuValues() {
        assertThrows(InvalidAgentMessageException.class,
                () -> CpuCharacteristicsValidator.validate(Map.of("processorName", "   ")));
        assertThrows(InvalidAgentMessageException.class,
                () -> CpuCharacteristicsValidator.validate(Map.of("cpuUtilizationPercent", -0.1)));
        assertThrows(InvalidAgentMessageException.class,
                () -> CpuCharacteristicsValidator.validate(Map.of("cpuUtilizationPercent", 100.1)));
        assertThrows(InvalidAgentMessageException.class,
                () -> CpuCharacteristicsValidator.validate(Map.of("cpuUtilizationPercent", Double.NaN)));
        assertThrows(InvalidAgentMessageException.class,
                () -> CpuCharacteristicsValidator.validate(Map.of("physicalCores", 0)));
        assertThrows(InvalidAgentMessageException.class,
                () -> CpuCharacteristicsValidator.validate(Map.of("logicalProcessors", -2)));
        assertThrows(InvalidAgentMessageException.class,
                () -> CpuCharacteristicsValidator.validate(Map.of("physicalCores", 4.5)));
    }

    @Test
    void dispatcherStoresValidCpuResultsAndRejectsInvalidCpuPayload() {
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
        ScanResponse initial = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.CPU)));
        UUID scanId = initial.scanId();
        Instant now = Instant.now();

        assertThrows(InvalidAgentMessageException.class, () -> dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_COMPLETED,
                UUID.randomUUID(),
                scanId,
                now,
                new ComponentCompletedPayload(
                        DiagnosticComponent.CPU,
                        "Completed",
                        Map.of("cpuUtilizationPercent", 150.0),
                        List.of(),
                        now
                )
        )));
        assertEquals(ScanStatus.PENDING, tracker.getCurrentScan().orElseThrow().status().state());

        Map<String, Object> validWithUnsupported = new LinkedHashMap<>();
        validWithUnsupported.put("processorName", "Intel Core i7");
        validWithUnsupported.put("cpuUtilizationPercent", null);
        validWithUnsupported.put("physicalCores", 8);
        validWithUnsupported.put("logicalProcessors", 16);

        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_COMPLETED,
                UUID.randomUUID(),
                scanId,
                now.plusSeconds(1),
                new ComponentCompletedPayload(
                        DiagnosticComponent.CPU,
                        "Completed",
                        validWithUnsupported,
                        List.of("Processor: Intel Core i7"),
                        now.plusSeconds(1)
                )
        ));

        ScanResponse completed = tracker.getCurrentScan().orElseThrow();
        assertEquals(ScanStatus.COMPLETED, completed.status().state());
        assertEquals(ComponentStatus.COMPLETED, completed.results().get(0).status());
        assertEquals("Intel Core i7", completed.results().get(0).characteristics().get("processorName"));
        assertNull(completed.results().get(0).characteristics().get("cpuUtilizationPercent"));
    }
}

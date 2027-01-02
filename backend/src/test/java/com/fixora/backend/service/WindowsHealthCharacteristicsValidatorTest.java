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

class WindowsHealthCharacteristicsValidatorTest {

    @Test
    void acceptsValidAndPartialUnsupportedWindowsHealthMetrics() {
        Map<String, Object> valid = new LinkedHashMap<>();
        valid.put("windowsVersion", "11");
        valid.put("buildNumber", "26100");
        valid.put("systemUptimeSeconds", 3600L);
        valid.put("observationWindowDays", 7);
        valid.put("recentCriticalErrors", 0);
        valid.put("recentUnexpectedShutdowns", 1);
        valid.put("recentBsodEvents", 0);
        valid.put("pendingUpdatesCount", null);
        WindowsHealthCharacteristicsValidator.validate(valid);
    }

    @Test
    void rejectsInvalidWindowsHealthValues() {
        assertThrows(InvalidAgentMessageException.class,
                () -> WindowsHealthCharacteristicsValidator.validate(Map.of("windowsVersion", "   ")));
        assertThrows(InvalidAgentMessageException.class,
                () -> WindowsHealthCharacteristicsValidator.validate(Map.of("buildNumber", "invalid-build")));
        assertThrows(InvalidAgentMessageException.class,
                () -> WindowsHealthCharacteristicsValidator.validate(Map.of("systemUptimeSeconds", -1L)));
        assertThrows(InvalidAgentMessageException.class,
                () -> WindowsHealthCharacteristicsValidator.validate(Map.of("observationWindowDays", 0)));
        assertThrows(InvalidAgentMessageException.class,
                () -> WindowsHealthCharacteristicsValidator.validate(Map.of("recentCriticalErrors", -1)));
        assertThrows(InvalidAgentMessageException.class,
                () -> WindowsHealthCharacteristicsValidator.validate(Map.of("recentUnexpectedShutdowns", -1)));
        assertThrows(InvalidAgentMessageException.class,
                () -> WindowsHealthCharacteristicsValidator.validate(Map.of("recentBsodEvents", -1)));
        assertThrows(InvalidAgentMessageException.class,
                () -> WindowsHealthCharacteristicsValidator.validate(Map.of("pendingUpdatesCount", -1)));
    }

    @Test
    void dispatcherValidatesStoresAndHandlesWindowsHealthLifecycle() {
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
        ScanResponse initial = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.WINDOWS_HEALTH)));
        UUID scanId = initial.scanId();
        Instant now = Instant.now();

        assertThrows(InvalidAgentMessageException.class, () -> dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_COMPLETED,
                UUID.randomUUID(),
                scanId,
                now,
                new ComponentCompletedPayload(
                        DiagnosticComponent.WINDOWS_HEALTH,
                        "Completed",
                        Map.of("recentBsodEvents", -2),
                        List.of(),
                        now
                )
        )));
        assertEquals(ScanStatus.PENDING, tracker.getCurrentScan().orElseThrow().status().state());

        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_STARTED,
                UUID.randomUUID(),
                scanId,
                now,
                new ComponentStartedPayload(DiagnosticComponent.WINDOWS_HEALTH, now)
        ));
        assertEquals(ScanStatus.RUNNING, tracker.getCurrentScan().orElseThrow().status().state());

        Map<String, Object> valid = new LinkedHashMap<>();
        valid.put("windowsVersion", "11");
        valid.put("buildNumber", "26100");
        valid.put("systemUptimeSeconds", 1800L);
        valid.put("observationWindowDays", 7);
        valid.put("recentCriticalErrors", 0);
        valid.put("recentUnexpectedShutdowns", 0);
        valid.put("recentBsodEvents", 0);
        valid.put("pendingUpdatesCount", null);

        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_COMPLETED,
                UUID.randomUUID(),
                scanId,
                now.plusSeconds(1),
                new ComponentCompletedPayload(
                        DiagnosticComponent.WINDOWS_HEALTH,
                        "Completed",
                        valid,
                        List.of("Windows Version: 11"),
                        now.plusSeconds(1)
                )
        ));

        ScanResponse completed = tracker.getCurrentScan().orElseThrow();
        assertEquals(ScanStatus.COMPLETED, completed.status().state());
        assertEquals(ComponentStatus.COMPLETED, completed.results().get(0).status());
        assertNull(completed.results().get(0).characteristics().get("pendingUpdatesCount"));

        // FAILED and NOT_SUPPORTED
        tracker.clear();
        ScanResponse second = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.WINDOWS_HEALTH)));
        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_FAILED,
                UUID.randomUUID(),
                second.scanId(),
                now.plusSeconds(2),
                new ComponentFailedPayload(DiagnosticComponent.WINDOWS_HEALTH, "Failed", now.plusSeconds(2))
        ));
        assertEquals(ComponentStatus.FAILED, tracker.getCurrentScan().orElseThrow().results().get(0).status());
        assertNull(tracker.getCurrentScan().orElseThrow().results().get(0).characteristics());

        tracker.clear();
        ScanResponse third = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.WINDOWS_HEALTH)));
        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_NOT_SUPPORTED,
                UUID.randomUUID(),
                third.scanId(),
                now.plusSeconds(3),
                new ComponentNotSupportedPayload(DiagnosticComponent.WINDOWS_HEALTH, "Not supported on this device", now.plusSeconds(3))
        ));
        assertEquals(ComponentStatus.NOT_SUPPORTED, tracker.getCurrentScan().orElseThrow().results().get(0).status());
    }
}

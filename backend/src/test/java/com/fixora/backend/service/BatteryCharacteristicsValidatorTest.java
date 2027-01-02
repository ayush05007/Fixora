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

class BatteryCharacteristicsValidatorTest {

    @Test
    void acceptsValidAndPartialUnsupportedBatteryMetrics() {
        Map<String, Object> valid = new LinkedHashMap<>();
        valid.put("batteryPercentage", 80.0);
        valid.put("chargingStatus", "CHARGING");
        valid.put("batteryHealthPercent", 90.0);
        valid.put("designCapacity", 50_000L);
        valid.put("fullChargeCapacity", 45_000L);
        BatteryCharacteristicsValidator.validate(valid);

        Map<String, Object> partial = new LinkedHashMap<>();
        partial.put("batteryPercentage", 60.0);
        partial.put("chargingStatus", "DISCHARGING");
        partial.put("batteryHealthPercent", null);
        partial.put("designCapacity", null);
        partial.put("fullChargeCapacity", null);
        BatteryCharacteristicsValidator.validate(partial);
    }

    @Test
    void rejectsInvalidAndInconsistentBatteryValues() {
        assertThrows(InvalidAgentMessageException.class,
                () -> BatteryCharacteristicsValidator.validate(Map.of("batteryPercentage", -1.0)));
        assertThrows(InvalidAgentMessageException.class,
                () -> BatteryCharacteristicsValidator.validate(Map.of("batteryPercentage", 101.0)));
        assertThrows(InvalidAgentMessageException.class,
                () -> BatteryCharacteristicsValidator.validate(Map.of("chargingStatus", "INVALID")));
        assertThrows(InvalidAgentMessageException.class,
                () -> BatteryCharacteristicsValidator.validate(Map.of("designCapacity", 0L)));
        assertThrows(InvalidAgentMessageException.class,
                () -> BatteryCharacteristicsValidator.validate(Map.of("fullChargeCapacity", -5L)));
        assertThrows(InvalidAgentMessageException.class,
                () -> BatteryCharacteristicsValidator.validate(Map.of(
                        "batteryHealthPercent", 85.0, "designCapacity", 50_000L)));
        assertThrows(InvalidAgentMessageException.class,
                () -> BatteryCharacteristicsValidator.validate(Map.of(
                        "batteryHealthPercent", 95.0, "designCapacity", 50_000L, "fullChargeCapacity", 40_000L)));
    }

    @Test
    void dispatcherValidatesStoresAndHandlesBatteryLifecycle() {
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
        ScanResponse initial = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.BATTERY)));
        UUID scanId = initial.scanId();
        Instant now = Instant.now();

        assertThrows(InvalidAgentMessageException.class, () -> dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_COMPLETED,
                UUID.randomUUID(),
                scanId,
                now,
                new ComponentCompletedPayload(
                        DiagnosticComponent.BATTERY,
                        "Completed",
                        Map.of("batteryPercentage", 150.0),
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
                new ComponentStartedPayload(DiagnosticComponent.BATTERY, now)
        ));
        assertEquals(ScanStatus.RUNNING, tracker.getCurrentScan().orElseThrow().status().state());

        Map<String, Object> valid = new LinkedHashMap<>();
        valid.put("batteryPercentage", 75.0);
        valid.put("chargingStatus", "NOT_CHARGING");
        valid.put("batteryHealthPercent", 90.0);
        valid.put("designCapacity", 50_000L);
        valid.put("fullChargeCapacity", 45_000L);

        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_COMPLETED,
                UUID.randomUUID(),
                scanId,
                now.plusSeconds(1),
                new ComponentCompletedPayload(
                        DiagnosticComponent.BATTERY,
                        "Completed",
                        valid,
                        List.of("Battery Level: 75.0%"),
                        now.plusSeconds(1)
                )
        ));

        ScanResponse completed = tracker.getCurrentScan().orElseThrow();
        assertEquals(ScanStatus.COMPLETED, completed.status().state());
        assertEquals(ComponentStatus.COMPLETED, completed.results().get(0).status());

        // FAILED and NOT_SUPPORTED (e.g., desktop PC)
        tracker.clear();
        ScanResponse second = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.BATTERY)));
        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_FAILED,
                UUID.randomUUID(),
                second.scanId(),
                now.plusSeconds(2),
                new ComponentFailedPayload(DiagnosticComponent.BATTERY, "Failed", now.plusSeconds(2))
        ));
        assertEquals(ComponentStatus.FAILED, tracker.getCurrentScan().orElseThrow().results().get(0).status());
        assertNull(tracker.getCurrentScan().orElseThrow().results().get(0).characteristics());

        tracker.clear();
        ScanResponse third = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.BATTERY)));
        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_NOT_SUPPORTED,
                UUID.randomUUID(),
                third.scanId(),
                now.plusSeconds(3),
                new ComponentNotSupportedPayload(DiagnosticComponent.BATTERY, "Not supported on this device", now.plusSeconds(3))
        ));
        assertEquals(ComponentStatus.NOT_SUPPORTED, tracker.getCurrentScan().orElseThrow().results().get(0).status());
    }
}

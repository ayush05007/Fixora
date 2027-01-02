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

class StorageCharacteristicsValidatorTest {

    @Test
    void acceptsValidMultipleDrivesAndUnsupportedFields() {
        Map<String, Object> cDrive = new LinkedHashMap<>();
        cDrive.put("driveName", "C:");
        cDrive.put("driveType", "SSD");
        cDrive.put("totalStorageBytes", 500_000_000_000L);
        cDrive.put("usedStorageBytes", 200_000_000_000L);
        cDrive.put("usedPercentage", 40.0);
        cDrive.put("availableStorageBytes", 300_000_000_000L);
        cDrive.put("healthStatus", null);

        Map<String, Object> dDrive = new LinkedHashMap<>();
        dDrive.put("driveName", "D:");
        dDrive.put("driveType", null);
        dDrive.put("totalStorageBytes", 1_000_000_000_000L);
        dDrive.put("usedStorageBytes", 480_000_000_000L);
        dDrive.put("usedPercentage", 48.0);
        dDrive.put("availableStorageBytes", 480_000_000_000L);
        dDrive.put("healthStatus", null);

        StorageCharacteristicsValidator.validate(Map.of("drives", List.of(cDrive, dDrive)));
    }

    @Test
    void rejectsInvalidAndInconsistentDriveValues() {
        assertThrows(InvalidAgentMessageException.class,
                () -> StorageCharacteristicsValidator.validate(Map.of("drives", List.of())));
        assertThrows(InvalidAgentMessageException.class,
                () -> StorageCharacteristicsValidator.validate(Map.of("drives", List.of(Map.of("driveName", "   ")))));
        assertThrows(InvalidAgentMessageException.class,
                () -> StorageCharacteristicsValidator.validate(Map.of("drives", List.of(
                        Map.of("driveName", "C:", "totalStorageBytes", 0L)))));
        assertThrows(InvalidAgentMessageException.class,
                () -> StorageCharacteristicsValidator.validate(Map.of("drives", List.of(
                        Map.of("driveName", "C:", "totalStorageBytes", 1000L, "usedStorageBytes", -1L)))));
        assertThrows(InvalidAgentMessageException.class,
                () -> StorageCharacteristicsValidator.validate(Map.of("drives", List.of(
                        Map.of("driveName", "C:", "totalStorageBytes", 1000L, "usedStorageBytes", 1200L)))));
        assertThrows(InvalidAgentMessageException.class,
                () -> StorageCharacteristicsValidator.validate(Map.of("drives", List.of(
                        Map.of("driveName", "C:", "totalStorageBytes", 1000L, "usedStorageBytes", 600L, "availableStorageBytes", 600L)))));
        assertThrows(InvalidAgentMessageException.class,
                () -> StorageCharacteristicsValidator.validate(Map.of("drives", List.of(
                        Map.of("driveName", "C:", "totalStorageBytes", 1000L, "usedStorageBytes", 500L, "availableStorageBytes", 500L, "usedPercentage", 95.0)))));
    }

    @Test
    void dispatcherValidatesStoresAndHandlesStorageLifecycle() {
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
        ScanResponse initial = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.STORAGE)));
        UUID scanId = initial.scanId();
        Instant now = Instant.now();

        assertThrows(InvalidAgentMessageException.class, () -> dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_COMPLETED,
                UUID.randomUUID(),
                scanId,
                now,
                new ComponentCompletedPayload(
                        DiagnosticComponent.STORAGE,
                        "Completed",
                        Map.of("drives", List.of(Map.of("driveName", "C:", "totalStorageBytes", -5L))),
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
                new ComponentStartedPayload(DiagnosticComponent.STORAGE, now)
        ));
        assertEquals(ScanStatus.RUNNING, tracker.getCurrentScan().orElseThrow().status().state());

        Map<String, Object> drive = new LinkedHashMap<>();
        drive.put("driveName", "C:");
        drive.put("driveType", "SSD");
        drive.put("totalStorageBytes", 500_000_000_000L);
        drive.put("usedStorageBytes", 250_000_000_000L);
        drive.put("usedPercentage", 50.0);
        drive.put("availableStorageBytes", 250_000_000_000L);
        drive.put("healthStatus", null);

        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_COMPLETED,
                UUID.randomUUID(),
                scanId,
                now.plusSeconds(1),
                new ComponentCompletedPayload(
                        DiagnosticComponent.STORAGE,
                        "Completed",
                        Map.of("drives", List.of(drive)),
                        List.of("Drive C: | Type: SSD | Total: 465.66 GB"),
                        now.plusSeconds(1)
                )
        ));

        ScanResponse completed = tracker.getCurrentScan().orElseThrow();
        assertEquals(ScanStatus.COMPLETED, completed.status().state());
        assertEquals(ComponentStatus.COMPLETED, completed.results().get(0).status());

        // FAILED and NOT_SUPPORTED
        tracker.clear();
        ScanResponse second = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.STORAGE)));
        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_FAILED,
                UUID.randomUUID(),
                second.scanId(),
                now.plusSeconds(2),
                new ComponentFailedPayload(DiagnosticComponent.STORAGE, "Failed", now.plusSeconds(2))
        ));
        assertEquals(ComponentStatus.FAILED, tracker.getCurrentScan().orElseThrow().results().get(0).status());
        assertNull(tracker.getCurrentScan().orElseThrow().results().get(0).characteristics());

        tracker.clear();
        ScanResponse third = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.STORAGE)));
        dispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_NOT_SUPPORTED,
                UUID.randomUUID(),
                third.scanId(),
                now.plusSeconds(3),
                new ComponentNotSupportedPayload(DiagnosticComponent.STORAGE, "Not supported on this device", now.plusSeconds(3))
        ));
        assertEquals(ComponentStatus.NOT_SUPPORTED, tracker.getCurrentScan().orElseThrow().results().get(0).status());
    }
}

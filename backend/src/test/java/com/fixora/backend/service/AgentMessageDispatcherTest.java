package com.fixora.backend.service;

import com.fixora.backend.dto.AgentMessageEnvelope;
import com.fixora.backend.dto.AgentMessagePayload;
import com.fixora.backend.dto.AgentMessageType;
import com.fixora.backend.dto.ComponentCompletedPayload;
import com.fixora.backend.dto.ComponentFailedPayload;
import com.fixora.backend.dto.ComponentNotSupportedPayload;
import com.fixora.backend.dto.ComponentProgressPayload;
import com.fixora.backend.dto.ComponentStartedPayload;
import com.fixora.backend.dto.ComponentStatus;
import com.fixora.backend.dto.DiagnosticComponent;
import com.fixora.backend.dto.ScanRequest;
import com.fixora.backend.dto.ScanResponse;
import com.fixora.backend.dto.ScanStatus;
import com.fixora.backend.dto.StartScanPayload;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentMessageDispatcherTest {

    private ActiveScanTracker activeScanTracker;
    private AgentConnectionService connectionService;
    private MessageDeduplicationTracker deduplicationTracker;
    private AgentMessageCodec codec;
    private List<String> sentPayloads;
    private AgentMessageDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        activeScanTracker = new ActiveScanTracker();
        connectionService = new AgentConnectionService(activeScanTracker);
        deduplicationTracker = new MessageDeduplicationTracker();
        codec = new AgentMessageCodec();
        sentPayloads = new ArrayList<>();
        dispatcher = new AgentMessageDispatcher(
                connectionService,
                activeScanTracker,
                deduplicationTracker,
                codec,
                (sessionId, rawJson) -> sentPayloads.add(rawJson)
        );
    }

    @Test
    void rejectsScanDispatchWhenAgentDisconnected() {
        assertThrows(
                DiagnosticService.AgentDisconnectedException.class,
                () -> dispatcher.dispatchStartScan(ScanRequest.comprehensive())
        );
        assertTrue(sentPayloads.isEmpty());
        assertTrue(activeScanTracker.getCurrentScan().isEmpty());
    }

    @Test
    void dispatchesComprehensiveAndIndividualStartScanCommands() {
        connectionService.markConnected("session-1");

        ScanResponse comprehensive = dispatcher.dispatchStartScan(ScanRequest.comprehensive());
        assertEquals(1, sentPayloads.size());
        AgentMessageEnvelope decoded = codec.decode(sentPayloads.get(0));
        assertEquals(AgentMessageType.START_SCAN, decoded.type());
        assertEquals(comprehensive.scanId(), decoded.scanId());
        StartScanPayload startPayload = assertInstanceOf(StartScanPayload.class, decoded.payload());
        assertEquals(6, startPayload.components().size());

        // Complete or clear before individual scan
        activeScanTracker.clear();
        sentPayloads.clear();

        ScanResponse individual = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.GPU)));
        assertEquals(1, sentPayloads.size());
        AgentMessageEnvelope decodedSingle = codec.decode(sentPayloads.get(0));
        assertEquals(individual.scanId(), decodedSingle.scanId());
        StartScanPayload singlePayload = assertInstanceOf(StartScanPayload.class, decodedSingle.payload());
        assertEquals(List.of(DiagnosticComponent.GPU), singlePayload.components());
    }

    @Test
    void processesAllIncomingComponentTypesAndCompletesScanWhenAllTerminal() {
        connectionService.markConnected("session-1");
        ScanResponse scan = dispatcher.dispatchStartScan(new ScanRequest(List.of(
                DiagnosticComponent.CPU,
                DiagnosticComponent.GPU,
                DiagnosticComponent.BATTERY
        )));
        UUID scanId = scan.scanId();
        Instant t0 = scan.createdAt();

        // COMPONENT_STARTED
        Optional<ScanResponse> afterStart = dispatcher.handleIncoming(msg(
                AgentMessageType.COMPONENT_STARTED, scanId, t0.plusSeconds(1),
                new ComponentStartedPayload(DiagnosticComponent.CPU, t0.plusSeconds(1))
        ));
        assertTrue(afterStart.isPresent());
        assertEquals(ScanStatus.RUNNING, afterStart.get().status().state());
        assertEquals(ComponentStatus.RUNNING, afterStart.get().results().get(0).status());

        // COMPONENT_PROGRESS
        Optional<ScanResponse> afterProgress = dispatcher.handleIncoming(msg(
                AgentMessageType.COMPONENT_PROGRESS, scanId, t0.plusSeconds(2),
                new ComponentProgressPayload(DiagnosticComponent.CPU, 60, "Checking frequency")
        ));
        assertTrue(afterProgress.isPresent());
        assertEquals("Checking frequency", afterProgress.get().results().get(0).summary());

        // COMPONENT_COMPLETED
        Optional<ScanResponse> afterCpuDone = dispatcher.handleIncoming(msg(
                AgentMessageType.COMPONENT_COMPLETED, scanId, t0.plusSeconds(3),
                new ComponentCompletedPayload(
                        DiagnosticComponent.CPU, "Completed", Map.of("cores", 8), List.of("8 cores"), t0.plusSeconds(3)
                )
        ));
        assertTrue(afterCpuDone.isPresent());
        assertEquals(1, afterCpuDone.get().progress().finishedCategories());
        assertEquals(ScanStatus.RUNNING, afterCpuDone.get().status().state());

        // COMPONENT_FAILED
        Optional<ScanResponse> afterGpuFail = dispatcher.handleIncoming(msg(
                AgentMessageType.COMPONENT_FAILED, scanId, t0.plusSeconds(4),
                new ComponentFailedPayload(DiagnosticComponent.GPU, "Failed", t0.plusSeconds(4))
        ));
        assertTrue(afterGpuFail.isPresent());
        assertEquals(2, afterGpuFail.get().progress().finishedCategories());
        assertNull(afterGpuFail.get().results().get(1).characteristics());

        // COMPONENT_NOT_SUPPORTED -> all 3 terminal -> overall COMPLETED
        Optional<ScanResponse> finalScan = dispatcher.handleIncoming(msg(
                AgentMessageType.COMPONENT_NOT_SUPPORTED, scanId, t0.plusSeconds(5),
                new ComponentNotSupportedPayload(DiagnosticComponent.BATTERY, "Not supported on this device", t0.plusSeconds(5))
        ));
        assertTrue(finalScan.isPresent());
        assertEquals(ScanStatus.COMPLETED, finalScan.get().status().state());
        assertEquals(3, finalScan.get().progress().finishedCategories());
        assertEquals(100, finalScan.get().progress().getPercentComplete());
    }

    @Test
    void ignoresDuplicateStaleMismatchedAndUnknownComponentMessages() {
        connectionService.markConnected("session-1");
        ScanResponse scan = dispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.CPU)));
        UUID scanId = scan.scanId();
        Instant t0 = scan.createdAt();

        AgentMessageEnvelope startMsg = msg(
                AgentMessageType.COMPONENT_STARTED, scanId, t0.plusSeconds(1),
                new ComponentStartedPayload(DiagnosticComponent.CPU, t0.plusSeconds(1))
        );
        assertTrue(dispatcher.handleIncoming(startMsg).isPresent());

        // Duplicate messageId ignored
        assertTrue(dispatcher.handleIncoming(startMsg).isEmpty());

        // Stale / mismatched scanId ignored
        assertTrue(dispatcher.handleIncoming(msg(
                AgentMessageType.COMPONENT_COMPLETED, UUID.randomUUID(), t0.plusSeconds(2),
                new ComponentCompletedPayload(DiagnosticComponent.CPU, "Completed", null, List.of(), t0.plusSeconds(2))
        )).isEmpty());

        // Component not part of scan ignored
        assertTrue(dispatcher.handleIncoming(msg(
                AgentMessageType.COMPONENT_STARTED, scanId, t0.plusSeconds(2),
                new ComponentStartedPayload(DiagnosticComponent.RAM, t0.plusSeconds(2))
        )).isEmpty());

        assertEquals(ComponentStatus.RUNNING, activeScanTracker.getCurrentScan().orElseThrow().results().get(0).status());
    }

    @Test
    void preventsTerminalStateRegression() {
        connectionService.markConnected("session-1");
        ScanResponse scan = dispatcher.dispatchStartScan(new ScanRequest(List.of(
                DiagnosticComponent.CPU, DiagnosticComponent.RAM
        )));
        UUID scanId = scan.scanId();
        Instant t0 = scan.createdAt();

        dispatcher.handleIncoming(msg(
                AgentMessageType.COMPONENT_COMPLETED, scanId, t0.plusSeconds(2),
                new ComponentCompletedPayload(DiagnosticComponent.CPU, "Completed", Map.of("cores", 8), List.of(), t0.plusSeconds(2))
        ));

        // Attempt to regress COMPLETED CPU back to RUNNING or FAILED
        assertTrue(dispatcher.handleIncoming(msg(
                AgentMessageType.COMPONENT_STARTED, scanId, t0.plusSeconds(3),
                new ComponentStartedPayload(DiagnosticComponent.CPU, t0.plusSeconds(3))
        )).isEmpty());
        assertTrue(dispatcher.handleIncoming(msg(
                AgentMessageType.COMPONENT_FAILED, scanId, t0.plusSeconds(4),
                new ComponentFailedPayload(DiagnosticComponent.CPU, "Failed", t0.plusSeconds(4))
        )).isEmpty());

        assertEquals(ComponentStatus.COMPLETED, activeScanTracker.getCurrentScan().orElseThrow().results().get(0).status());
    }

    @Test
    void disconnectDuringScanPreservesCompletedAndMarksUnfinishedFailed() {
        connectionService.markConnected("session-1");
        ScanResponse scan = dispatcher.dispatchStartScan(new ScanRequest(List.of(
                DiagnosticComponent.CPU, DiagnosticComponent.RAM
        )));
        UUID scanId = scan.scanId();
        Instant t0 = scan.createdAt();

        dispatcher.handleIncoming(msg(
                AgentMessageType.COMPONENT_COMPLETED, scanId, t0.plusSeconds(2),
                new ComponentCompletedPayload(DiagnosticComponent.CPU, "Completed", Map.of("cores", 8), List.of(), t0.plusSeconds(2))
        ));

        connectionService.markDisconnected("session-1");

        ScanResponse current = activeScanTracker.getCurrentScan().orElseThrow();
        assertEquals(ScanStatus.INTERRUPTED, current.status().state());
        assertEquals(ComponentStatus.COMPLETED, current.results().get(0).status());
        assertEquals(ComponentStatus.FAILED, current.results().get(1).status());

        // Late updates after INTERRUPTED are ignored
        assertTrue(dispatcher.handleIncoming(msg(
                AgentMessageType.COMPONENT_COMPLETED, scanId, t0.plusSeconds(5),
                new ComponentCompletedPayload(DiagnosticComponent.RAM, "Completed", null, List.of(), t0.plusSeconds(5))
        )).isEmpty());
    }

    @Test
    void sendFailureInterruptsScanAndThrowsAgentDisconnected() {
        AgentMessageDispatcher failingDispatcher = new AgentMessageDispatcher(
                connectionService,
                activeScanTracker,
                deduplicationTracker,
                codec,
                (sessionId, rawJson) -> {
                    throw new IOException("Socket closed");
                }
        );
        connectionService.markConnected("session-1");

        assertThrows(
                DiagnosticService.AgentDisconnectedException.class,
                () -> failingDispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.CPU)))
        );
        assertEquals(ScanStatus.INTERRUPTED, activeScanTracker.getCurrentScan().orElseThrow().status().state());
    }

    private AgentMessageEnvelope msg(
            AgentMessageType type,
            UUID scanId,
            Instant timestamp,
            AgentMessagePayload payload
    ) {
        return new AgentMessageEnvelope(type, UUID.randomUUID(), scanId, timestamp, payload);
    }
}

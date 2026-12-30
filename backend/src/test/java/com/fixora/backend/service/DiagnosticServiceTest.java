package com.fixora.backend.service;

import com.fixora.backend.dto.AgentMessageEnvelope;
import com.fixora.backend.dto.AgentMessageType;
import com.fixora.backend.dto.ComponentCompletedPayload;
import com.fixora.backend.dto.ComponentStartedPayload;
import com.fixora.backend.dto.DiagnosticComponent;
import com.fixora.backend.dto.ScanRequest;
import com.fixora.backend.dto.ScanResponse;
import com.fixora.backend.dto.ScanStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiagnosticServiceTest {

    @Test
    void concurrentUpdatesAndStatusReadsRemainConsistent() throws Exception {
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
        DiagnosticService diagnosticService = new DiagnosticService(dispatcher, tracker);

        connectionService.markConnected("session-1");
        ScanResponse initial = diagnosticService.requestScan(ScanRequest.comprehensive());
        UUID scanId = initial.scanId();
        Instant t0 = initial.createdAt();

        CountDownLatch writerDone = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> writer = executor.submit(() -> {
                try {
                    int offset = 1;
                    for (DiagnosticComponent component : DiagnosticComponent.values()) {
                        dispatcher.handleIncoming(new AgentMessageEnvelope(
                                AgentMessageType.COMPONENT_STARTED,
                                UUID.randomUUID(),
                                scanId,
                                t0.plusSeconds(offset++),
                                new ComponentStartedPayload(component, t0.plusSeconds(offset))
                        ));
                        dispatcher.handleIncoming(new AgentMessageEnvelope(
                                AgentMessageType.COMPONENT_COMPLETED,
                                UUID.randomUUID(),
                                scanId,
                                t0.plusSeconds(offset++),
                                new ComponentCompletedPayload(
                                        component,
                                        "Completed",
                                        Map.of("checked", true),
                                        List.of("Checked " + component),
                                        t0.plusSeconds(offset)
                                )
                        ));
                    }
                } finally {
                    writerDone.countDown();
                }
            });

            Future<Integer> reader = executor.submit(() -> {
                int reads = 0;
                while (!writerDone.await(1, TimeUnit.MILLISECONDS)) {
                    ScanResponse snapshot = diagnosticService.getScanStatus(scanId);
                    assertEquals(6, snapshot.results().size());
                    assertEquals(6, snapshot.progress().totalCategories());
                    long terminalCount = snapshot.results().stream().filter(r -> r.status().isTerminal()).count();
                    assertEquals(terminalCount, snapshot.progress().finishedCategories());
                    reads++;
                }
                return reads;
            });

            writer.get(5, TimeUnit.SECONDS);
            assertTrue(reader.get(5, TimeUnit.SECONDS) >= 0);

            ScanResponse finalSnapshot = diagnosticService.getScanStatus(scanId);
            assertEquals(ScanStatus.COMPLETED, finalSnapshot.status().state());
            assertEquals(100, finalSnapshot.progress().getPercentComplete());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void throwsScanNotFoundWhenUnknownOrNull() {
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
        DiagnosticService service = new DiagnosticService(dispatcher, tracker);

        assertThrows(IllegalArgumentException.class, () -> service.getScanStatus(null));
        assertThrows(DiagnosticService.ScanNotFoundException.class, () -> service.getScanStatus(UUID.randomUUID()));
    }
}

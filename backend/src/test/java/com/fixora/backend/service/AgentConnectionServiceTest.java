package com.fixora.backend.service;

import com.fixora.backend.dto.AgentConnectionState;
import com.fixora.backend.dto.AgentConnectionStatus;
import com.fixora.backend.dto.ComponentDiagnosticResult;
import com.fixora.backend.dto.ComponentStatus;
import com.fixora.backend.dto.DiagnosticComponent;
import com.fixora.backend.dto.DiagnosticStatus;
import com.fixora.backend.dto.ScanProgress;
import com.fixora.backend.dto.ScanResponse;
import com.fixora.backend.dto.ScanStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentConnectionServiceTest {

    @Test
    void startsDisconnectedWithNullSessionId() {
        ActiveScanTracker tracker = new ActiveScanTracker();
        AgentConnectionService service = new AgentConnectionService(tracker);

        AgentConnectionStatus status = service.getStatus();
        assertEquals(AgentConnectionState.DISCONNECTED, status.state());
        assertNull(status.sessionId());
        assertFalse(service.isConnected());
    }

    @Test
    void connectsAndDisconnectsSingleSession() {
        ActiveScanTracker tracker = new ActiveScanTracker();
        AgentConnectionService service = new AgentConnectionService(tracker);

        AgentConnectionStatus connected = service.markConnected("session-1");
        assertEquals(AgentConnectionState.CONNECTED, connected.state());
        assertEquals("session-1", connected.sessionId());
        assertTrue(service.isConnected());

        boolean disconnected = service.markDisconnected("session-1");
        assertTrue(disconnected);
        assertEquals(AgentConnectionState.DISCONNECTED, service.getStatus().state());
        assertNull(service.getStatus().sessionId());
        assertFalse(service.isConnected());
    }

    @Test
    void rejectsSecondConnectionWhileAlreadyConnected() {
        ActiveScanTracker tracker = new ActiveScanTracker();
        AgentConnectionService service = new AgentConnectionService(tracker);

        service.markConnected("session-1");

        assertThrows(IllegalStateException.class, () -> service.markConnected("session-2"));
        assertEquals("session-1", service.getStatus().sessionId());
    }

    @Test
    void rejectsNullOrBlankSessionIds() {
        ActiveScanTracker tracker = new ActiveScanTracker();
        AgentConnectionService service = new AgentConnectionService(tracker);

        assertThrows(IllegalArgumentException.class, () -> service.markConnected(null));
        assertThrows(IllegalArgumentException.class, () -> service.markConnected("   "));
        assertThrows(IllegalArgumentException.class, () -> service.markDisconnected(null));
        assertThrows(IllegalArgumentException.class, () -> service.markDisconnected("   "));
    }

    @Test
    void staleDisconnectDoesNotDropActiveSession() {
        ActiveScanTracker tracker = new ActiveScanTracker();
        AgentConnectionService service = new AgentConnectionService(tracker);

        service.markConnected("session-1");

        assertFalse(service.markDisconnected("stale-session"));
        assertTrue(service.isConnected());
        assertEquals("session-1", service.getStatus().sessionId());
    }

    @Test
    void disconnectInterruptsActiveScanAndDoesNotReconnectAutomatically() {
        ActiveScanTracker tracker = new ActiveScanTracker();
        AgentConnectionService service = new AgentConnectionService(tracker);

        Instant created = Instant.now().minusSeconds(10);
        List<ComponentDiagnosticResult> results = List.of(
                new ComponentDiagnosticResult(DiagnosticComponent.CPU, ComponentStatus.COMPLETED, "Completed", null, List.of(), created, created.plusSeconds(2), null),
                new ComponentDiagnosticResult(DiagnosticComponent.RAM, ComponentStatus.RUNNING, null, null, List.of(), created.plusSeconds(1), null, null)
        );
        ScanResponse activeScan = new ScanResponse(
                UUID.randomUUID(),
                new DiagnosticStatus(ScanStatus.RUNNING, "Running", created.plusSeconds(2)),
                ScanProgress.fromResults(results),
                results,
                created,
                null
        );
        tracker.setActiveScan(activeScan);

        service.markConnected("session-1");
        assertTrue(service.markDisconnected("session-1"));
        assertFalse(service.isConnected());

        ScanResponse current = tracker.getCurrentScan().orElseThrow();
        assertEquals(ScanStatus.INTERRUPTED, current.status().state());
        assertEquals("Interrupted", current.status().message());
        assertEquals(ComponentStatus.COMPLETED, current.results().get(0).status());
        assertEquals(ComponentStatus.FAILED, current.results().get(1).status());
        assertEquals("Failed", current.results().get(1).summary());
        assertNull(current.results().get(1).characteristics());
        assertNull(current.results().get(1).errorMessage());
    }

    @Test
    void allowsExplicitNewSessionAfterDisconnect() {
        ActiveScanTracker tracker = new ActiveScanTracker();
        AgentConnectionService service = new AgentConnectionService(tracker);

        service.markConnected("session-1");
        assertTrue(service.markDisconnected("session-1"));

        AgentConnectionStatus reconnected = service.markConnected("session-2");
        assertEquals(AgentConnectionState.CONNECTED, reconnected.state());
        assertEquals("session-2", reconnected.sessionId());
    }

    @Test
    void connectionStatusValidationEnforcesSessionIdRules() {
        Instant now = Instant.now();

        assertThrows(IllegalArgumentException.class,
                () -> new AgentConnectionStatus(AgentConnectionState.DISCONNECTED, "session-1", now));
        assertThrows(IllegalArgumentException.class,
                () -> new AgentConnectionStatus(AgentConnectionState.CONNECTED, null, now));
        assertThrows(IllegalArgumentException.class,
                () -> new AgentConnectionStatus(AgentConnectionState.CONNECTED, "   ", now));
    }
}

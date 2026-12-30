package com.fixora.backend.service;

import com.fixora.backend.config.AgentWebSocketProperties;
import com.fixora.backend.dto.ComponentDiagnosticResult;
import com.fixora.backend.dto.ComponentStatus;
import com.fixora.backend.dto.DiagnosticComponent;
import com.fixora.backend.dto.DiagnosticStatus;
import com.fixora.backend.dto.ScanProgress;
import com.fixora.backend.dto.ScanResponse;
import com.fixora.backend.dto.ScanStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PongMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentWebSocketHeartbeatTest {

    @TempDir
    Path tempDir;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void heartbeatTimeoutDisconnectsStaleSessionAndInterruptsActiveScan() throws Exception {
        ActiveScanTracker tracker = new ActiveScanTracker();
        AgentConnectionService connectionService = new AgentConnectionService(tracker);
        PairingTokenService tokenService = new PairingTokenService(
                new LocalFilePairingTokenStore(tempDir.resolve("pairing.token")),
                connectionService
        );
        PairingToken preloadedToken = tokenService.getOrCreateToken();
        AgentWebSocketProperties properties = new AgentWebSocketProperties(500, 60, 150, List.of());
        AgentWebSocketHandler handler = new AgentWebSocketHandler(
                connectionService, tokenService, new AgentMessageCodec(), properties
        );

        try {
            WebSocketSession session = mock(WebSocketSession.class);
            when(session.getId()).thenReturn("ws-heartbeat-1");
            when(session.isOpen()).thenReturn(true);

            List<String> sent = new ArrayList<>();
            doAnswer(inv -> {
                Object msg = inv.getArgument(0);
                if (msg instanceof TextMessage tm) {
                    sent.add(tm.getPayload());
                }
                return null;
            }).when(session).sendMessage(any());

            handler.afterConnectionEstablished(session);
            JsonNode challenge = jsonMapper.readTree(sent.get(0));
            String proof = AgentWebSocketHandler.computeChallengeProof(
                    preloadedToken,
                    challenge.get("nonce").asString(),
                    challenge.get("challengeId").asString()
            );
            String authResp = jsonMapper.writeValueAsString(Map.of(
                    "type", "AUTH_RESPONSE",
                    "challengeId", challenge.get("challengeId").asString(),
                    "proof", proof
            ));
            handler.handleTextMessage(session, new TextMessage(authResp));
            assertTrue(connectionService.isConnected());

            // Set an active scan
            Instant created = Instant.now().minusSeconds(5);
            List<ComponentDiagnosticResult> results = List.of(
                    ComponentDiagnosticResult.pending(DiagnosticComponent.CPU)
            );
            tracker.setActiveScan(new ScanResponse(
                    UUID.randomUUID(),
                    new DiagnosticStatus(ScanStatus.RUNNING, "Running", created),
                    ScanProgress.fromResults(results),
                    results,
                    created,
                    null
            ));

            // Do not send PongMessage; wait past staleTimeoutMs (150ms)
            long deadline = System.currentTimeMillis() + 2000;
            while (connectionService.isConnected() && System.currentTimeMillis() < deadline) {
                Thread.sleep(25);
            }

            assertFalse(connectionService.isConnected());
            verify(session, atLeastOnce()).close(CloseStatus.SESSION_NOT_RELIABLE);
            assertEquals(ScanStatus.INTERRUPTED, tracker.getCurrentScan().orElseThrow().status().state());
            assertEquals(ComponentStatus.FAILED, tracker.getCurrentScan().orElseThrow().results().get(0).status());
        } finally {
            handler.destroy();
        }
    }

    @Test
    void pongMessageKeepsAuthenticatedSessionAliveAndStaleCloseDoesNotDropNewerSession() throws Exception {
        ActiveScanTracker tracker = new ActiveScanTracker();
        AgentConnectionService connectionService = new AgentConnectionService(tracker);
        PairingTokenService tokenService = new PairingTokenService(
                new LocalFilePairingTokenStore(tempDir.resolve("pairing2.token")),
                connectionService
        );
        PairingToken preloadedToken = tokenService.getOrCreateToken();
        AgentWebSocketProperties properties = new AgentWebSocketProperties(500, 60, 220, List.of());
        AgentWebSocketHandler handler = new AgentWebSocketHandler(
                connectionService, tokenService, new AgentMessageCodec(), properties
        );

        try {
            WebSocketSession activeSession = mock(WebSocketSession.class);
            when(activeSession.getId()).thenReturn("ws-active");
            when(activeSession.isOpen()).thenReturn(true);

            List<String> sent = new ArrayList<>();
            doAnswer(inv -> {
                if (inv.getArgument(0) instanceof TextMessage tm) {
                    sent.add(tm.getPayload());
                }
                return null;
            }).when(activeSession).sendMessage(any());

            handler.afterConnectionEstablished(activeSession);
            JsonNode challenge = jsonMapper.readTree(sent.get(0));
            String proof = AgentWebSocketHandler.computeChallengeProof(
                    preloadedToken,
                    challenge.get("nonce").asString(),
                    challenge.get("challengeId").asString()
            );
            handler.handleTextMessage(activeSession, new TextMessage(jsonMapper.writeValueAsString(Map.of(
                    "type", "AUTH_RESPONSE",
                    "challengeId", challenge.get("challengeId").asString(),
                    "proof", proof
            ))));

            // Send Pong before stale timeout expires
            Thread.sleep(120);
            handler.handlePongMessage(activeSession, new PongMessage());
            Thread.sleep(120);
            assertTrue(connectionService.isConnected());

            // Closing a stale/different session must NOT disconnect ws-active
            WebSocketSession staleSession = mock(WebSocketSession.class);
            when(staleSession.getId()).thenReturn("ws-stale");
            handler.afterConnectionClosed(staleSession, CloseStatus.NORMAL);

            assertTrue(connectionService.isConnected());
            assertEquals("ws-active", connectionService.getStatus().sessionId());
        } finally {
            handler.destroy();
        }
    }
}

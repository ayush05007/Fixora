package com.fixora.backend.service;

import com.fixora.backend.dto.ComponentDiagnosticResult;
import com.fixora.backend.dto.ComponentStatus;
import com.fixora.backend.dto.DiagnosticComponent;
import com.fixora.backend.dto.DiagnosticStatus;
import com.fixora.backend.dto.ScanProgress;
import com.fixora.backend.dto.ScanRequest;
import com.fixora.backend.dto.ScanResponse;
import com.fixora.backend.dto.ScanStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AgentWebSocketIntegrationTest {

    @TempDir
    static Path tempDir;

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("fixora.agent.token-path", () -> tempDir.resolve("Fixora").resolve("pairing.token").toString());
        registry.add("fixora.agent.ws.auth-timeout-ms", () -> "400");
        registry.add("fixora.agent.ws.ping-interval-ms", () -> "150");
        registry.add("fixora.agent.ws.stale-timeout-ms", () -> "450");
    }

    @LocalServerPort
    private int port;

    @Autowired
    private AgentConnectionService agentConnectionService;

    @Autowired
    private ActiveScanTracker activeScanTracker;

    @Autowired
    private PairingTokenService pairingTokenService;

    @Autowired
    private DiagnosticService diagnosticService;

    @Autowired
    private AgentMessageCodec messageCodec;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final StandardWebSocketClient client = new StandardWebSocketClient();

    @AfterEach
    void cleanup() {
        String activeId = agentConnectionService.getStatus().sessionId();
        if (activeId != null) {
            agentConnectionService.markDisconnected(activeId);
        }
        activeScanTracker.clear();
    }

    @Test
    void connectsAndAuthenticatesOverLocalhostWithAbsentOrigin() throws Exception {
        TestAgentClient agent = connectAuthenticatedAgent();

        assertTrue(agentConnectionService.isConnected());
        assertNotNull(agentConnectionService.getStatus().sessionId());

        agent.session.close();
        waitUntilDisconnected();
        assertFalse(agentConnectionService.isConnected());
    }

    @Test
    void rejectsUnexpectedOriginAtHandshake() {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.setOrigin("https://evil.example");

        assertThrows(ExecutionException.class, () ->
                client.execute(new TestAgentClient(), headers, wsUri()).get(3, TimeUnit.SECONDS)
        );
        assertFalse(agentConnectionService.isConnected());
    }

    @Test
    void closesUnauthenticatedConnectionOnAuthTimeout() throws Exception {
        TestAgentClient silentClient = new TestAgentClient();
        client.execute(silentClient, new WebSocketHttpHeaders(), wsUri()).get(3, TimeUnit.SECONDS);

        JsonNode challenge = jsonMapper.readTree(silentClient.messages.poll(2, TimeUnit.SECONDS));
        assertEquals("AUTH_CHALLENGE", challenge.get("type").asString());
        assertFalse(agentConnectionService.isConnected());

        assertTrue(silentClient.closedLatch.await(3, TimeUnit.SECONDS));
        assertFalse(agentConnectionService.isConnected());
    }

    @Test
    void rejectsInvalidAuthProofAndPreventsReplay() throws Exception {
        // Invalid proof
        TestAgentClient badClient = new TestAgentClient();
        client.execute(badClient, new WebSocketHttpHeaders(), wsUri()).get(3, TimeUnit.SECONDS);

        JsonNode challenge = jsonMapper.readTree(badClient.messages.poll(2, TimeUnit.SECONDS));
        String badResponse = jsonMapper.writeValueAsString(Map.of(
                "type", "AUTH_RESPONSE",
                "challengeId", challenge.get("challengeId").asString(),
                "proof", "invalid-proof-value"
        ));
        badClient.session.sendMessage(new TextMessage(badResponse));

        assertTrue(badClient.closedLatch.await(3, TimeUnit.SECONDS));
        assertFalse(agentConnectionService.isConnected());

        // Replay of an older valid response against a new challenge
        TestAgentClient firstClient = connectAuthenticatedAgent();
        firstClient.session.close();
        waitUntilDisconnected();

        TestAgentClient replayClient = new TestAgentClient();
        client.execute(replayClient, new WebSocketHttpHeaders(), wsUri()).get(3, TimeUnit.SECONDS);
        replayClient.messages.poll(2, TimeUnit.SECONDS); // new challenge ignored
        replayClient.session.sendMessage(new TextMessage(firstClient.lastAuthResponseJson));

        assertTrue(replayClient.closedLatch.await(3, TimeUnit.SECONDS));
        assertFalse(agentConnectionService.isConnected());
    }

    @Test
    void rejectsDiagnosticMessagesBeforeAuthentication() throws Exception {
        TestAgentClient unauthClient = new TestAgentClient();
        client.execute(unauthClient, new WebSocketHttpHeaders(), wsUri()).get(3, TimeUnit.SECONDS);
        unauthClient.messages.poll(2, TimeUnit.SECONDS); // AUTH_CHALLENGE

        String prematureMsg = jsonMapper.writeValueAsString(Map.of(
                "type", "COMPONENT_STARTED",
                "messageId", UUID.randomUUID().toString(),
                "scanId", UUID.randomUUID().toString(),
                "timestamp", Instant.now().toString(),
                "payload", Map.of("component", "CPU", "startedAt", Instant.now().toString())
        ));
        unauthClient.session.sendMessage(new TextMessage(prematureMsg));

        assertTrue(unauthClient.closedLatch.await(3, TimeUnit.SECONDS));
        assertFalse(agentConnectionService.isConnected());
    }

    @Test
    void rejectsSecondConcurrentAgentWhileFirstIsConnected() throws Exception {
        TestAgentClient first = connectAuthenticatedAgent();

        assertThrows(ExecutionException.class, () ->
                client.execute(new TestAgentClient(), new WebSocketHttpHeaders(), wsUri()).get(3, TimeUnit.SECONDS)
        );
        assertTrue(agentConnectionService.isConnected());

        first.session.close();
        waitUntilDisconnected();
    }

    @Test
    void disconnectInterruptsActiveScanWithoutAutoRestart() throws Exception {
        TestAgentClient agent = connectAuthenticatedAgent();

        Instant created = Instant.now().minusSeconds(5);
        List<ComponentDiagnosticResult> results = List.of(
                ComponentDiagnosticResult.pending(DiagnosticComponent.CPU)
        );
        ScanResponse activeScan = new ScanResponse(
                UUID.randomUUID(),
                new DiagnosticStatus(ScanStatus.RUNNING, "Running", created),
                ScanProgress.fromResults(results),
                results,
                created,
                null
        );
        activeScanTracker.setActiveScan(activeScan);

        agent.session.close();
        waitUntilDisconnected();

        ScanResponse current = activeScanTracker.getCurrentScan().orElseThrow();
        assertEquals(ScanStatus.INTERRUPTED, current.status().state());
        assertEquals(ComponentStatus.FAILED, current.results().get(0).status());
    }

    @Test
    void dispatchesStartScanOverWebSocketAndProcessesIncomingComponentCompletion() throws Exception {
        TestAgentClient agent = connectAuthenticatedAgent();

        ScanResponse initial = diagnosticService.requestScan(new ScanRequest(List.of(DiagnosticComponent.CPU)));
        assertEquals(ScanStatus.PENDING, initial.status().state());

        String startRaw = agent.messages.poll(2, TimeUnit.SECONDS);
        assertNotNull(startRaw);
        var startEnvelope = messageCodec.decode(startRaw);
        assertEquals(com.fixora.backend.dto.AgentMessageType.START_SCAN, startEnvelope.type());
        assertEquals(initial.scanId(), startEnvelope.scanId());

        String completedJson = messageCodec.encode(new com.fixora.backend.dto.AgentMessageEnvelope(
                com.fixora.backend.dto.AgentMessageType.COMPONENT_COMPLETED,
                UUID.randomUUID(),
                initial.scanId(),
                Instant.now(),
                new com.fixora.backend.dto.ComponentCompletedPayload(
                        DiagnosticComponent.CPU, "Completed", Map.of("cores", 8), List.of("8 cores"), Instant.now()
                )
        ));
        agent.session.sendMessage(new TextMessage(completedJson));

        long deadline = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < deadline) {
            ScanResponse current = activeScanTracker.getCurrentScan().orElseThrow();
            if (current.status().state() == ScanStatus.COMPLETED) {
                break;
            }
            Thread.sleep(25);
        }

        ScanResponse finalScan = activeScanTracker.getCurrentScan().orElseThrow();
        assertEquals(ScanStatus.COMPLETED, finalScan.status().state());
        assertEquals(ComponentStatus.COMPLETED, finalScan.results().get(0).status());
        assertEquals(100, finalScan.progress().getPercentComplete());
    }

    @Test
    void backendAndAgentComputeIdenticalHmacProofForKnownVector() throws Exception {
        PairingToken fixedToken = new PairingToken("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA");
        String nonce = "fixed-nonce-value";
        String challengeId = "11111111-1111-1111-1111-111111111111";

        String backendProof = AgentWebSocketHandler.computeChallengeProof(fixedToken, nonce, challengeId);

        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(
                fixedToken.value().getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"
        ));
        String expectedProof = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                mac.doFinal((nonce + ":" + challengeId).getBytes(java.nio.charset.StandardCharsets.UTF_8))
        );

        assertEquals(expectedProof, backendProof);
    }

    private TestAgentClient connectAuthenticatedAgent() throws Exception {
        TestAgentClient agent = new TestAgentClient();
        client.execute(agent, new WebSocketHttpHeaders(), wsUri()).get(3, TimeUnit.SECONDS);

        String challengeRaw = agent.messages.poll(2, TimeUnit.SECONDS);
        assertNotNull(challengeRaw);
        JsonNode challenge = jsonMapper.readTree(challengeRaw);
        assertEquals("AUTH_CHALLENGE", challenge.get("type").asString());

        String nonce = challenge.get("nonce").asString();
        String challengeId = challenge.get("challengeId").asString();
        String proof = AgentWebSocketHandler.computeChallengeProof(
                pairingTokenService.getOrCreateToken(), nonce, challengeId
        );

        String responseJson = jsonMapper.writeValueAsString(Map.of(
                "type", "AUTH_RESPONSE",
                "challengeId", challengeId,
                "proof", proof
        ));
        agent.lastAuthResponseJson = responseJson;
        agent.session.sendMessage(new TextMessage(responseJson));

        String okRaw = agent.messages.poll(2, TimeUnit.SECONDS);
        assertNotNull(okRaw);
        JsonNode ok = jsonMapper.readTree(okRaw);
        assertEquals("AUTH_OK", ok.get("type").asString());
        return agent;
    }

    private void waitUntilDisconnected() throws InterruptedException {
        long deadline = System.currentTimeMillis() + 3000;
        while (agentConnectionService.isConnected() && System.currentTimeMillis() < deadline) {
            Thread.sleep(25);
        }
    }

    private URI wsUri() {
        return URI.create("ws://127.0.0.1:" + port + "/ws/agent");
    }

    private static final class TestAgentClient extends TextWebSocketHandler {
        private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
        private final CountDownLatch closedLatch = new CountDownLatch(1);
        private volatile WebSocketSession session;
        private volatile String lastAuthResponseJson;

        @Override
        public void afterConnectionEstablished(WebSocketSession session) {
            this.session = session;
        }

        @Override
        protected void handleTextMessage(WebSocketSession session, TextMessage message) {
            messages.offer(message.getPayload());
        }

        @Override
        public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
            closedLatch.countDown();
        }
    }
}

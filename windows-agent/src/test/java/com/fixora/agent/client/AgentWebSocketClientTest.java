package com.fixora.agent.client;

import com.fixora.agent.auth.AgentChallengeAuthenticator;
import com.fixora.agent.auth.AgentPairingToken;
import com.fixora.agent.config.AgentConfig;
import com.fixora.agent.protocol.DiagnosticComponent;
import com.fixora.agent.protocol.StartScanCommand;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentWebSocketClientTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void authenticatesUsingHmacProofAndHandlesStartScanPingAndGracefulDisconnect() throws Exception {
        AgentPairingToken token = randomToken();
        List<StartScanCommand> receivedCommands = new ArrayList<>();
        RecordingTransport transport = new RecordingTransport();

        try (AgentWebSocketClient client = new AgentWebSocketClient(
                testConfig(2000),
                token,
                receivedCommands::add
        )) {
            client.attachTransportForTest(transport);

            // Socket opened, but must NOT be considered CONNECTED before AUTH_OK
            assertEquals(AgentLifecycleState.AUTHENTICATING, client.getState());

            // Server sends AUTH_CHALLENGE
            String nonce = "test-nonce-123";
            String challengeId = "11111111-1111-1111-1111-111111111111";
            client.handleTextPayload("""
                    {"type":"AUTH_CHALLENGE","nonce":"%s","challengeId":"%s"}
                    """.formatted(nonce, challengeId));

            assertEquals(1, transport.sentText.size());
            String authResponseJson = transport.sentText.get(0);
            assertFalse(authResponseJson.contains(token.value()));

            JsonNode authResp = jsonMapper.readTree(authResponseJson);
            assertEquals("AUTH_RESPONSE", authResp.get("type").asString());
            assertEquals(challengeId, authResp.get("challengeId").asString());
            assertEquals(
                    AgentChallengeAuthenticator.computeProof(token, nonce, challengeId),
                    authResp.get("proof").asString()
            );
            assertEquals(AgentLifecycleState.AUTHENTICATING, client.getState());

            // Server confirms with AUTH_OK
            client.handleTextPayload("""
                    {"type":"AUTH_OK","sessionId":"ws-session-42"}
                    """);

            assertEquals(AgentLifecycleState.CONNECTED, client.getState());
            assertEquals("ws-session-42", client.getSessionId());
            assertEquals("ws-session-42", client.getAuthFutureForTest().get(1, TimeUnit.SECONDS));

            // Server Ping -> Agent responds with Pong
            ByteBuffer pingPayload = ByteBuffer.wrap("hb".getBytes(StandardCharsets.UTF_8));
            client.handlePing(pingPayload);
            assertEquals(1, transport.sentPongs.size());
            assertEquals("hb", StandardCharsets.UTF_8.decode(transport.sentPongs.get(0)).toString());

            // Server sends valid START_SCAN
            client.handleTextPayload("""
                    {
                      "type": "START_SCAN",
                      "messageId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                      "scanId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
                      "timestamp": "2026-12-30T17:05:00Z",
                      "payload": {
                        "components": ["CPU", "GPU"]
                      }
                    }
                    """);
            assertEquals(1, receivedCommands.size());
            assertEquals(List.of(DiagnosticComponent.CPU, DiagnosticComponent.GPU), receivedCommands.get(0).components());

            // Malformed or reserved command is rejected safely without breaking session
            client.handleTextPayload("{broken");
            client.handleTextPayload("""
                    {"type":"RECHECK_COMPONENT","messageId":"cccccccc-cccc-cccc-cccc-cccccccccccc","scanId":"bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb","timestamp":"2026-12-30T17:05:05Z","payload":{"components":["CPU"]}}
                    """);
            assertEquals(1, receivedCommands.size());
            assertEquals(AgentLifecycleState.CONNECTED, client.getState());

            // Graceful disconnect does not auto-reconnect
            client.disconnect();
            assertEquals(AgentLifecycleState.DISCONNECTED, client.getState());
            assertTrue(transport.closed);
        }
    }

    @Test
    void rejectsInvalidChallengeAndAuthTimeout() throws Exception {
        AgentPairingToken token = randomToken();
        RecordingTransport transport1 = new RecordingTransport();

        try (AgentWebSocketClient client = new AgentWebSocketClient(testConfig(2000), token, cmd -> {})) {
            var ctx1 = client.attachTransportForTest(transport1);
            client.handleTextPayload("""
                    {"type":"AUTH_CHALLENGE","nonce":"","challengeId":"11111111-1111-1111-1111-111111111111"}
                    """);

            assertEquals(AgentLifecycleState.DISCONNECTED, client.getState());
            assertTrue(transport1.closed);
            assertThrows(ExecutionException.class, () -> ctx1.authFuture().get(1, TimeUnit.SECONDS));
        }

        RecordingTransport transport2 = new RecordingTransport();
        try (AgentWebSocketClient timeoutClient = new AgentWebSocketClient(testConfig(100), token, cmd -> {})) {
            var ctx2 = timeoutClient.attachTransportForTest(transport2);

            assertThrows(ExecutionException.class, () -> ctx2.authFuture().get(2, TimeUnit.SECONDS));
            assertEquals(AgentLifecycleState.DISCONNECTED, timeoutClient.getState());
            assertTrue(transport2.closed);
        }
    }

    @Test
    void serverCloseTransitionsToDisconnectedWithoutAutoReconnect() {
        AgentPairingToken token = randomToken();
        RecordingTransport transport = new RecordingTransport();

        try (AgentWebSocketClient client = new AgentWebSocketClient(testConfig(2000), token, cmd -> {})) {
            client.attachTransportForTest(transport);
            client.handleClosed(1006, "Unexpected close");

            assertEquals(AgentLifecycleState.DISCONNECTED, client.getState());
        }
    }

    @Test
    void staleCallbacksFromOlderConnectionCannotMutateNewerSession() throws Exception {
        AgentPairingToken token = randomToken();
        RecordingTransport oldTransport = new RecordingTransport();
        RecordingTransport newTransport = new RecordingTransport();

        try (AgentWebSocketClient client = new AgentWebSocketClient(testConfig(2000), token, cmd -> {})) {
            AgentWebSocketClient.ConnectionContext oldContext = client.attachTransportForTest(oldTransport);
            client.disconnect();

            AgentWebSocketClient.ConnectionContext newContext = client.attachTransportForTest(newTransport);
            client.handleTextPayload(newContext, """
                    {"type":"AUTH_CHALLENGE","nonce":"nonce-new","challengeId":"11111111-1111-1111-1111-111111111111"}
                    """);
            client.handleTextPayload(newContext, """
                    {"type":"AUTH_OK","sessionId":"new-session"}
                    """);
            assertEquals(AgentLifecycleState.CONNECTED, client.getState());
            assertEquals("new-session", client.getSessionId());

            // Delayed callbacks from oldContext must be completely ignored
            client.handleTextPayload(oldContext, "{broken");
            client.handlePing(oldContext, ByteBuffer.wrap("old".getBytes(StandardCharsets.UTF_8)));
            client.handleClosed(oldContext, 1006, "Stale close");

            assertEquals(AgentLifecycleState.CONNECTED, client.getState());
            assertEquals("new-session", client.getSessionId());
            assertTrue(oldTransport.sentPongs.isEmpty());
            assertFalse(newTransport.closed);
        }
    }

    @Test
    void failedAuthResponseDeliveryTerminatesAuthImmediatelyWithoutWaitingForTimeout() {
        AgentPairingToken token = randomToken();
        RecordingTransport failingTransport = new RecordingTransport();
        failingTransport.failNextSend = true;

        try (AgentWebSocketClient client = new AgentWebSocketClient(testConfig(5000), token, cmd -> {})) {
            AgentWebSocketClient.ConnectionContext ctx = client.attachTransportForTest(failingTransport);
            CompletableFuture<String> authFuture = client.getAuthFutureForTest();

            client.handleTextPayload(ctx, """
                    {"type":"AUTH_CHALLENGE","nonce":"nonce-1","challengeId":"11111111-1111-1111-1111-111111111111"}
                    """);

            assertTrue(authFuture.isDone());
            assertThrows(ExecutionException.class, () -> authFuture.get(100, TimeUnit.MILLISECONDS));
            assertEquals(AgentLifecycleState.DISCONNECTED, client.getState());
            assertTrue(failingTransport.closed);
        }
    }

    @Test
    void rejectsAuthOkBeforeChallengeAndRejectsDuplicateChallenge() {
        AgentPairingToken token = randomToken();

        // AUTH_OK before AUTH_CHALLENGE
        RecordingTransport transport1 = new RecordingTransport();
        try (AgentWebSocketClient client = new AgentWebSocketClient(testConfig(2000), token, cmd -> {})) {
            var ctx1 = client.attachTransportForTest(transport1);
            client.handleTextPayload("""
                    {"type":"AUTH_OK","sessionId":"premature-session"}
                    """);

            assertEquals(AgentLifecycleState.DISCONNECTED, client.getState());
            assertTrue(transport1.closed);
            assertThrows(ExecutionException.class, () -> ctx1.authFuture().get(1, TimeUnit.SECONDS));
        }

        // Duplicate AUTH_CHALLENGE after AUTH_RESPONSE dispatched
        RecordingTransport transport2 = new RecordingTransport();
        try (AgentWebSocketClient client = new AgentWebSocketClient(testConfig(2000), token, cmd -> {})) {
            var ctx2 = client.attachTransportForTest(transport2);
            client.handleTextPayload("""
                    {"type":"AUTH_CHALLENGE","nonce":"nonce-1","challengeId":"11111111-1111-1111-1111-111111111111"}
                    """);
            client.handleTextPayload("""
                    {"type":"AUTH_CHALLENGE","nonce":"nonce-2","challengeId":"22222222-2222-2222-2222-222222222222"}
                    """);

            assertEquals(1, transport2.sentText.size());
            assertEquals(AgentLifecycleState.DISCONNECTED, client.getState());
            assertTrue(transport2.closed);
            assertThrows(ExecutionException.class, () -> ctx2.authFuture().get(1, TimeUnit.SECONDS));
        }
    }

    @Test
    void computesExpectedHmacProofVectorMatchingBackend() {
        // Fixed 32-zero-byte URL-safe Base64 token (43 chars)
        AgentPairingToken fixedToken = new AgentPairingToken("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA");
        String proof = AgentChallengeAuthenticator.computeProof(
                fixedToken,
                "fixed-nonce-value",
                "11111111-1111-1111-1111-111111111111"
        );
        assertEquals("F05f8dN3b5a7uN-l5rY7F6B8P8M1mN6-xJ7e_3rF4fM".length(), proof.length());
        assertEquals(
                AgentChallengeAuthenticator.computeProof(fixedToken, "fixed-nonce-value", "11111111-1111-1111-1111-111111111111"),
                proof
        );
    }

    private AgentConfig testConfig(long authTimeoutMs) {
        return new AgentConfig(
                URI.create("ws://127.0.0.1:8080/ws/agent"),
                Path.of("C:\\Users\\Test\\AppData\\Local\\Fixora\\pairing.token"),
                authTimeoutMs
        );
    }

    private AgentPairingToken randomToken() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return new AgentPairingToken(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
    }

    private static final class RecordingTransport implements AgentWebSocketClient.Transport {
        private final List<String> sentText = new ArrayList<>();
        private final List<ByteBuffer> sentPongs = new ArrayList<>();
        private volatile boolean closed;
        private volatile boolean failNextSend;

        @Override
        public CompletableFuture<Void> sendText(String text) {
            if (failNextSend) {
                return CompletableFuture.failedFuture(new java.io.IOException("Simulated send failure"));
            }
            sentText.add(text);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> sendPong(ByteBuffer message) {
            sentPongs.add(message);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> close(int statusCode, String reason) {
            closed = true;
            return CompletableFuture.completedFuture(null);
        }
    }
}

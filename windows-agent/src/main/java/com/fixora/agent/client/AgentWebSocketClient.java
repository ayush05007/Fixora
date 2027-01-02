package com.fixora.agent.client;

import com.fixora.agent.auth.AgentChallengeAuthenticator;
import com.fixora.agent.auth.AgentPairingToken;
import com.fixora.agent.config.AgentConfig;
import com.fixora.agent.protocol.AgentProtocolParser;
import com.fixora.agent.protocol.StartScanCommand;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Localhost-only WebSocket client for the Fixora Windows Diagnostic Agent.
 * Implements the backend's HMAC-SHA256 challenge-response handshake,
 * RFC 6455 Ping/Pong responses, and START_SCAN command validation.
 * Isolates each connection attempt to prevent stale callbacks from mutating a newer session.
 * Does not automatically reconnect on disconnection.
 */
public class AgentWebSocketClient implements AutoCloseable {

    interface Transport {
        CompletableFuture<Void> sendText(String text);

        CompletableFuture<Void> sendPong(ByteBuffer message);

        CompletableFuture<Void> close(int statusCode, String reason);
    }

    private enum AuthPhase {
        AWAITING_CHALLENGE,
        RESPONSE_DISPATCHED,
        AUTHENTICATED
    }

    private final AgentConfig config;
    private final AgentPairingToken pairingToken;
    private final AgentCommandHandler commandHandler;
    private final AgentProtocolParser protocolParser;
    private final JsonMapper jsonMapper;
    private final ScheduledExecutorService scheduler;

    private volatile AgentLifecycleState state = AgentLifecycleState.DISCONNECTED;
    private volatile String sessionId;
    private volatile Instant lastActivityAt;
    private ConnectionContext activeConnection;

    public AgentWebSocketClient(
            AgentConfig config,
            AgentPairingToken pairingToken,
            AgentCommandHandler commandHandler
    ) {
        this.config = Objects.requireNonNull(config, "config must not be null");
        this.pairingToken = Objects.requireNonNull(pairingToken, "pairingToken must not be null");
        this.commandHandler = Objects.requireNonNull(commandHandler, "commandHandler must not be null");
        this.protocolParser = new AgentProtocolParser();
        this.jsonMapper = JsonMapper.builder().build();
        this.scheduler = Executors.newScheduledThreadPool(1, r -> {
            Thread thread = new Thread(r, "fixora-windows-agent-timer");
            thread.setDaemon(true);
            return thread;
        });
    }

    public AgentLifecycleState getState() {
        return state;
    }

    public String getSessionId() {
        return sessionId;
    }

    public Instant getLastActivityAt() {
        return lastActivityAt;
    }

    public synchronized CompletableFuture<String> connect() {
        if (state != AgentLifecycleState.DISCONNECTED) {
            throw new IllegalStateException("Agent client is already active in state: " + state);
        }

        state = AgentLifecycleState.CONNECTING;
        sessionId = null;
        CompletableFuture<String> future = new CompletableFuture<>();
        ConnectionContext context = new ConnectionContext(future);
        this.activeConnection = context;

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(config.authTimeoutMs()))
                .build();

        httpClient.newWebSocketBuilder()
                .connectTimeout(Duration.ofMillis(config.authTimeoutMs()))
                .buildAsync(config.backendWebSocketUri(), new Listener(context))
                .whenComplete((ws, error) -> {
                    if (error != null) {
                        handleConnectionFailure(context, error);
                    }
                });

        return future;
    }

    public synchronized CompletableFuture<Void> sendDiagnosticMessage(String rawJson) {
        Objects.requireNonNull(rawJson, "rawJson must not be null");
        if (rawJson.getBytes(StandardCharsets.UTF_8).length > protocolParser.getMaxMessageBytes()) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Message exceeds size limit"));
        }
        ConnectionContext context = this.activeConnection;
        if (state != AgentLifecycleState.CONNECTED || context == null
                || context.authPhase != AuthPhase.AUTHENTICATED || context.transport == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("Agent is not connected and authenticated"));
        }
        return context.transport.sendText(rawJson);
    }

    public synchronized void disconnect() {
        if (state == AgentLifecycleState.DISCONNECTED || state == AgentLifecycleState.CLOSING) {
            return;
        }
        ConnectionContext context = this.activeConnection;
        state = AgentLifecycleState.CLOSING;
        if (context != null) {
            cancelAuthTimeout(context);
            Transport active = context.transport;
            if (active != null) {
                active.close(WebSocket.NORMAL_CLOSURE, "Agent shutdown");
            }
            completeAuthFailure(context, new IllegalStateException("Agent disconnected"));
            this.activeConnection = null;
        }
        state = AgentLifecycleState.DISCONNECTED;
        sessionId = null;
    }

    @Override
    public void close() {
        disconnect();
        scheduler.shutdownNow();
    }

    // Package-private hooks for deterministic unit testing
    synchronized ConnectionContext attachTransportForTest(Transport testTransport) {
        CompletableFuture<String> future = new CompletableFuture<>();
        ConnectionContext context = new ConnectionContext(future);
        context.transport = Objects.requireNonNull(testTransport);
        this.activeConnection = context;
        this.sessionId = null;
        onTransportOpened(context);
        return context;
    }

    CompletableFuture<String> getAuthFutureForTest() {
        ConnectionContext context = this.activeConnection;
        return (context != null) ? context.authFuture : null;
    }

    synchronized void handleTextPayload(String payload) {
        if (activeConnection != null) {
            handleTextPayload(activeConnection, payload);
        }
    }

    synchronized void handleTextPayload(ConnectionContext context, String payload) {
        if (!isCurrentConnection(context)) {
            return;
        }

        lastActivityAt = Instant.now();

        if (payload.getBytes(StandardCharsets.UTF_8).length > protocolParser.getMaxMessageBytes()) {
            failAndClose(context, 1009, "Message too big", new IllegalArgumentException("Message exceeds size limit"));
            return;
        }

        if (state == AgentLifecycleState.AUTHENTICATING) {
            handleAuthenticationMessage(context, payload);
            return;
        }

        if (state == AgentLifecycleState.CONNECTED && context.authPhase == AuthPhase.AUTHENTICATED) {
            handleDiagnosticCommand(payload);
        }
    }

    synchronized void handlePing(ByteBuffer message) {
        if (activeConnection != null) {
            handlePing(activeConnection, message);
        }
    }

    synchronized void handlePing(ConnectionContext context, ByteBuffer message) {
        if (!isCurrentConnection(context)) {
            return;
        }
        lastActivityAt = Instant.now();
        Transport active = context.transport;
        if (active != null && (state == AgentLifecycleState.CONNECTED || state == AgentLifecycleState.AUTHENTICATING)) {
            ByteBuffer copy = duplicateBuffer(message);
            active.sendPong(copy);
        }
    }

    synchronized void handleClosed(int statusCode, String reason) {
        if (activeConnection != null) {
            handleClosed(activeConnection, statusCode, reason);
        }
    }

    synchronized void handleClosed(ConnectionContext context, int statusCode, String reason) {
        if (!isCurrentConnection(context)) {
            return;
        }
        cancelAuthTimeout(context);
        this.activeConnection = null;
        this.sessionId = null;
        this.state = AgentLifecycleState.DISCONNECTED;
        completeAuthFailure(context, new IllegalStateException("WebSocket closed (" + statusCode + ")"));
    }

    private synchronized void onTransportOpened(ConnectionContext context) {
        if (!isCurrentConnection(context)) {
            if (context.transport != null) {
                context.transport.close(WebSocket.NORMAL_CLOSURE, "Stale connection");
            }
            return;
        }
        state = AgentLifecycleState.AUTHENTICATING;
        lastActivityAt = Instant.now();
        scheduleAuthTimeout(context);
    }

    private void handleAuthenticationMessage(ConnectionContext context, String payload) {
        JsonNode root;
        try {
            root = jsonMapper.readTree(payload);
        } catch (JacksonException ex) {
            failAndClose(context, 1008, "Malformed authentication message", ex);
            return;
        }

        if (root == null || !root.isObject()) {
            failAndClose(context, 1008, "Invalid authentication message", new IllegalArgumentException("Expected JSON object"));
            return;
        }

        String type = textField(root, "type");
        if ("AUTH_CHALLENGE".equals(type)) {
            if (context.authPhase != AuthPhase.AWAITING_CHALLENGE) {
                failAndClose(context, 1008, "Duplicate authentication challenge",
                        new IllegalStateException("Unexpected duplicate AUTH_CHALLENGE"));
                return;
            }

            String nonce = textField(root, "nonce");
            String challengeId = textField(root, "challengeId");
            if (nonce == null || nonce.isBlank() || challengeId == null || challengeId.isBlank()) {
                failAndClose(context, 1008, "Invalid challenge",
                        new IllegalArgumentException("Missing nonce or challengeId"));
                return;
            }

            String proof = AgentChallengeAuthenticator.computeProof(pairingToken, nonce, challengeId);
            String responseJson;
            try {
                responseJson = jsonMapper.writeValueAsString(Map.of(
                        "type", "AUTH_RESPONSE",
                        "challengeId", challengeId,
                        "proof", proof
                ));
            } catch (JacksonException ex) {
                failAndClose(context, 1011, "Failed to serialize auth response", ex);
                return;
            }

            Transport active = context.transport;
            if (active == null) {
                failAndClose(context, 1011, "No active transport", new IllegalStateException("Transport unavailable"));
                return;
            }

            context.authPhase = AuthPhase.RESPONSE_DISPATCHED;
            CompletableFuture<Void> sendFuture = active.sendText(responseJson);
            if (sendFuture == null) {
                failAndClose(context, 1011, "Failed to send authentication response",
                        new IllegalStateException("Transport returned null send future"));
                return;
            }
            sendFuture.whenComplete((ignored, error) -> {
                if (error != null) {
                    onAuthResponseSendFailed(context, error);
                }
            });
            return;
        }

        if ("AUTH_OK".equals(type)) {
            if (context.authPhase != AuthPhase.RESPONSE_DISPATCHED) {
                failAndClose(context, 1008, "Unexpected AUTH_OK",
                        new IllegalStateException("AUTH_OK received before AUTH_CHALLENGE and AUTH_RESPONSE"));
                return;
            }

            String assignedSessionId = textField(root, "sessionId");
            if (assignedSessionId == null || assignedSessionId.isBlank()) {
                failAndClose(context, 1008, "Missing sessionId",
                        new IllegalArgumentException("Missing sessionId in AUTH_OK"));
                return;
            }

            cancelAuthTimeout(context);
            context.authPhase = AuthPhase.AUTHENTICATED;
            this.sessionId = assignedSessionId;
            this.state = AgentLifecycleState.CONNECTED;
            if (!context.authFuture.isDone()) {
                context.authFuture.complete(assignedSessionId);
            }
            return;
        }

        failAndClose(context, 1008, "Unexpected pre-auth message",
                new IllegalArgumentException("Unexpected message before authentication"));
    }

    private synchronized void onAuthResponseSendFailed(ConnectionContext context, Throwable error) {
        if (!isCurrentConnection(context) || context.authPhase == AuthPhase.AUTHENTICATED) {
            return;
        }
        failAndClose(context, 1011, "Failed to send authentication response", error);
    }

    private void handleDiagnosticCommand(String payload) {
        try {
            StartScanCommand command = protocolParser.parseStartScanCommand(payload);
            commandHandler.onStartScan(command);
        } catch (IllegalArgumentException ex) {
            // Safely ignore/reject malformed or unsupported commands without disconnecting or fabricating results.
        }
    }

    private void scheduleAuthTimeout(ConnectionContext context) {
        cancelAuthTimeout(context);
        context.authTimeoutTask = scheduler.schedule(
                () -> onAuthTimeout(context),
                config.authTimeoutMs(),
                TimeUnit.MILLISECONDS
        );
    }

    private synchronized void onAuthTimeout(ConnectionContext context) {
        if (!isCurrentConnection(context)) {
            return;
        }
        if (state == AgentLifecycleState.AUTHENTICATING || state == AgentLifecycleState.CONNECTING) {
            failAndClose(context, 1008, "Authentication timeout", new IllegalStateException("Authentication timed out"));
        }
    }

    private void cancelAuthTimeout(ConnectionContext context) {
        ScheduledFuture<?> task = context.authTimeoutTask;
        if (task != null) {
            task.cancel(false);
            context.authTimeoutTask = null;
        }
    }

    private synchronized void handleConnectionFailure(ConnectionContext context, Throwable error) {
        if (!isCurrentConnection(context)) {
            return;
        }
        cancelAuthTimeout(context);
        this.activeConnection = null;
        this.sessionId = null;
        this.state = AgentLifecycleState.DISCONNECTED;
        completeAuthFailure(context, error);
    }

    private synchronized void failAndClose(ConnectionContext context, int statusCode, String reason, Throwable error) {
        if (!isCurrentConnection(context)) {
            return;
        }
        cancelAuthTimeout(context);
        state = AgentLifecycleState.CLOSING;
        Transport active = context.transport;
        if (active != null) {
            active.close(statusCode, reason);
        }
        this.activeConnection = null;
        this.sessionId = null;
        this.state = AgentLifecycleState.DISCONNECTED;
        completeAuthFailure(context, error);
    }

    private boolean isCurrentConnection(ConnectionContext context) {
        return context != null && context == this.activeConnection;
    }

    private void completeAuthFailure(ConnectionContext context, Throwable error) {
        if (!context.authFuture.isDone()) {
            context.authFuture.completeExceptionally(error);
        }
    }

    private String textField(JsonNode root, String fieldName) {
        JsonNode node = root.get(fieldName);
        return (node != null && node.isString()) ? node.asString() : null;
    }

    private ByteBuffer duplicateBuffer(ByteBuffer source) {
        if (source == null) {
            return ByteBuffer.allocate(0);
        }
        ByteBuffer dup = source.asReadOnlyBuffer();
        ByteBuffer copy = ByteBuffer.allocate(dup.remaining());
        copy.put(dup);
        copy.flip();
        return copy;
    }

    static final class ConnectionContext {
        private final CompletableFuture<String> authFuture;
        private final StringBuilder frameBuffer = new StringBuilder();
        private volatile Transport transport;
        private volatile AuthPhase authPhase = AuthPhase.AWAITING_CHALLENGE;
        private volatile ScheduledFuture<?> authTimeoutTask;

        private ConnectionContext(CompletableFuture<String> authFuture) {
            this.authFuture = authFuture;
        }

        CompletableFuture<String> authFuture() {
            return authFuture;
        }
    }

    private final class Listener implements WebSocket.Listener {

        private final ConnectionContext context;

        private Listener(ConnectionContext context) {
            this.context = context;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            synchronized (AgentWebSocketClient.this) {
                context.transport = new JdkWebSocketTransport(webSocket);
                onTransportOpened(context);
            }
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            synchronized (context.frameBuffer) {
                context.frameBuffer.append(data);
                if (context.frameBuffer.toString().getBytes(StandardCharsets.UTF_8).length > protocolParser.getMaxMessageBytes()) {
                    context.frameBuffer.setLength(0);
                    failAndClose(context, 1009, "Message too big", new IllegalArgumentException("Message exceeds size limit"));
                    return null;
                }
                if (last) {
                    String completePayload = context.frameBuffer.toString();
                    context.frameBuffer.setLength(0);
                    handleTextPayload(context, completePayload);
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onPing(WebSocket webSocket, ByteBuffer message) {
            handlePing(context, message);
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            handleClosed(context, statusCode, reason);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            handleConnectionFailure(context, error);
        }
    }

    private static final class JdkWebSocketTransport implements Transport {

        private final WebSocket webSocket;
        private final Object sendLock = new Object();
        private CompletableFuture<Void> pendingTextSend = CompletableFuture.completedFuture(null);

        private JdkWebSocketTransport(WebSocket webSocket) {
            this.webSocket = webSocket;
        }

        @Override
        public CompletableFuture<Void> sendText(String text) {
            synchronized (sendLock) {
                CompletableFuture<Void> next = pendingTextSend
                        .handle((ignored, error) -> null)
                        .thenCompose(ignored -> webSocket.sendText(text, true).thenApply(ws -> (Void) null));
                pendingTextSend = next;
                return next;
            }
        }

        @Override
        public CompletableFuture<Void> sendPong(ByteBuffer message) {
            return webSocket.sendPong(message).thenApply(ws -> null);
        }

        @Override
        public CompletableFuture<Void> close(int statusCode, String reason) {
            return webSocket.sendClose(statusCode, reason).thenApply(ws -> null);
        }
    }
}

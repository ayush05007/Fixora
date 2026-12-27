package com.fixora.backend.service;

import com.fixora.backend.config.AgentWebSocketProperties;
import com.fixora.backend.dto.AgentMessageEnvelope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.PongMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Handles the authenticated WebSocket connection lifecycle for the Windows Diagnostic Agent.
 * Enforces an HMAC-SHA256 challenge-response handshake before marking a session connected,
 * plus RFC 6455 Ping/Pong heartbeats and safe disconnect cleanup.
 */
@Component
public class AgentWebSocketHandler extends TextWebSocketHandler implements DisposableBean, AgentSessionSender {

    private static final Logger log = LoggerFactory.getLogger(AgentWebSocketHandler.class);
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final int NONCE_BYTES = 32;

    private final AgentConnectionService agentConnectionService;
    private final PairingTokenService pairingTokenService;
    private final AgentMessageCodec messageCodec;
    private final AgentWebSocketProperties properties;
    private final ObjectProvider<AgentMessageDispatcher> dispatcherProvider;
    private final JsonMapper jsonMapper;
    private final SecureRandom secureRandom;
    private final ScheduledExecutorService scheduler;
    private final Map<String, SessionState> sessions = new ConcurrentHashMap<>();

    public AgentWebSocketHandler(
            AgentConnectionService agentConnectionService,
            PairingTokenService pairingTokenService,
            AgentMessageCodec messageCodec,
            AgentWebSocketProperties properties
    ) {
        this(agentConnectionService, pairingTokenService, messageCodec, properties, null);
    }

    @Autowired
    public AgentWebSocketHandler(
            AgentConnectionService agentConnectionService,
            PairingTokenService pairingTokenService,
            AgentMessageCodec messageCodec,
            AgentWebSocketProperties properties,
            ObjectProvider<AgentMessageDispatcher> dispatcherProvider
    ) {
        this.agentConnectionService = Objects.requireNonNull(agentConnectionService);
        this.pairingTokenService = Objects.requireNonNull(pairingTokenService);
        this.messageCodec = Objects.requireNonNull(messageCodec);
        this.properties = Objects.requireNonNull(properties);
        this.dispatcherProvider = dispatcherProvider;
        this.jsonMapper = JsonMapper.builder().build();
        this.secureRandom = new SecureRandom();
        this.scheduler = Executors.newScheduledThreadPool(1, r -> {
            Thread thread = new Thread(r, "fixora-agent-ws-timer");
            thread.setDaemon(true);
            return thread;
        });
    }

    @Override
    public void sendToSession(String sessionId, String rawJson) throws IOException {
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(rawJson, "rawJson must not be null");

        SessionState state = sessions.get(sessionId);
        if (state == null || !state.authenticated || !state.session.isOpen()) {
            throw new IOException("No active authenticated WebSocket session");
        }
        synchronized (state.session) {
            state.session.sendMessage(new TextMessage(rawJson));
        }
    }

    public static String computeChallengeProof(PairingToken token, String nonce, String challengeId) {
        Objects.requireNonNull(token, "token must not be null");
        Objects.requireNonNull(nonce, "nonce must not be null");
        Objects.requireNonNull(challengeId, "challengeId must not be null");
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            SecretKeySpec keySpec = new SecretKeySpec(
                    token.value().getBytes(StandardCharsets.UTF_8),
                    HMAC_ALGORITHM
            );
            mac.init(keySpec);
            byte[] digest = mac.doFinal((nonce + ":" + challengeId).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Unable to compute HMAC-SHA256 challenge proof", ex);
        }
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String sessionId = session.getId();
        String nonce = generateNonce();
        String challengeId = UUID.randomUUID().toString();

        SessionState state = new SessionState(session, nonce, challengeId);
        sessions.put(sessionId, state);

        state.authTimeoutTask = scheduler.schedule(
                () -> handleAuthTimeout(sessionId),
                properties.authTimeoutMs(),
                TimeUnit.MILLISECONDS
        );

        try {
            String challengeJson = jsonMapper.writeValueAsString(Map.of(
                    "type", "AUTH_CHALLENGE",
                    "nonce", nonce,
                    "challengeId", challengeId
            ));
            session.sendMessage(new TextMessage(challengeJson));
        } catch (IOException | JacksonException ex) {
            closeSafely(session, CloseStatus.SERVER_ERROR);
            cleanupSession(sessionId);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        String sessionId = session.getId();
        SessionState state = sessions.get(sessionId);
        if (state == null) {
            closeSafely(session, CloseStatus.POLICY_VIOLATION);
            return;
        }

        String payload = message.getPayload();
        if (payload.getBytes(StandardCharsets.UTF_8).length > messageCodec.getMaxMessageBytes()) {
            closeSafely(session, new CloseStatus(1009, "Message too big"));
            return;
        }

        state.lastActivityAt = Instant.now();

        if (!state.authenticated) {
            handleAuthResponse(state, payload);
            return;
        }

        try {
            AgentMessageEnvelope envelope = messageCodec.decode(payload);
            AgentMessageDispatcher dispatcher = (dispatcherProvider != null)
                    ? dispatcherProvider.getIfAvailable()
                    : null;
            if (dispatcher != null) {
                dispatcher.handleIncoming(envelope);
            }
        } catch (InvalidAgentMessageException ex) {
            log.warn("Rejected invalid message from authenticated agent session={}", sessionId);
        }
    }

    @Override
    protected void handlePongMessage(WebSocketSession session, PongMessage message) {
        SessionState state = sessions.get(session.getId());
        if (state != null) {
            state.lastActivityAt = Instant.now();
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.warn("WebSocket transport error for agent session={}", session.getId());
        closeSafely(session, CloseStatus.SERVER_ERROR);
        cleanupSession(session.getId());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        cleanupSession(session.getId());
    }

    private void handleAuthResponse(SessionState state, String rawPayload) {
        String sessionId = state.session.getId();
        if (state.challengeConsumed) {
            closeSafely(state.session, CloseStatus.POLICY_VIOLATION);
            return;
        }
        state.challengeConsumed = true;

        JsonNode root;
        try {
            root = jsonMapper.readTree(rawPayload);
        } catch (JacksonException ex) {
            closeSafely(state.session, CloseStatus.POLICY_VIOLATION);
            return;
        }

        if (root == null || !root.isObject()) {
            closeSafely(state.session, CloseStatus.POLICY_VIOLATION);
            return;
        }

        String type = textField(root, "type");
        String challengeId = textField(root, "challengeId");
        String proof = textField(root, "proof");

        if (!"AUTH_RESPONSE".equals(type)
                || !state.challengeId.equals(challengeId)
                || proof == null
                || proof.isBlank()) {
            closeSafely(state.session, CloseStatus.POLICY_VIOLATION);
            return;
        }

        PairingToken expectedToken = pairingTokenService.getOrCreateToken();
        String expectedProof = computeChallengeProof(expectedToken, state.nonce, state.challengeId);

        boolean proofValid = MessageDigest.isEqual(
                expectedProof.getBytes(StandardCharsets.UTF_8),
                proof.getBytes(StandardCharsets.UTF_8)
        );

        if (!proofValid) {
            log.warn("Rejected agent authentication attempt for session={}", sessionId);
            closeSafely(state.session, CloseStatus.POLICY_VIOLATION);
            return;
        }

        try {
            agentConnectionService.markConnected(sessionId);
        } catch (IllegalStateException ex) {
            log.warn("Rejected concurrent agent connection for session={}", sessionId);
            closeSafely(state.session, CloseStatus.POLICY_VIOLATION);
            return;
        }

        state.authenticated = true;
        state.lastActivityAt = Instant.now();
        if (state.authTimeoutTask != null) {
            state.authTimeoutTask.cancel(false);
        }

        state.heartbeatTask = scheduler.scheduleAtFixedRate(
                () -> sendHeartbeatOrCloseStale(sessionId),
                properties.pingIntervalMs(),
                properties.pingIntervalMs(),
                TimeUnit.MILLISECONDS
        );

        try {
            String authOkJson = jsonMapper.writeValueAsString(Map.of(
                    "type", "AUTH_OK",
                    "sessionId", sessionId
            ));
            state.session.sendMessage(new TextMessage(authOkJson));
        } catch (IOException | JacksonException ex) {
            closeSafely(state.session, CloseStatus.SERVER_ERROR);
            cleanupSession(sessionId);
        }
    }

    private void handleAuthTimeout(String sessionId) {
        SessionState state = sessions.get(sessionId);
        if (state != null && !state.authenticated) {
            log.warn("Closing unauthenticated agent session={} after auth timeout", sessionId);
            closeSafely(state.session, CloseStatus.POLICY_VIOLATION);
            cleanupSession(sessionId);
        }
    }

    private void sendHeartbeatOrCloseStale(String sessionId) {
        SessionState state = sessions.get(sessionId);
        if (state == null || !state.authenticated || !state.session.isOpen()) {
            return;
        }

        long idleMs = Instant.now().toEpochMilli() - state.lastActivityAt.toEpochMilli();
        if (idleMs > properties.staleTimeoutMs()) {
            log.warn("Closing stale agent session={} after {} ms without activity", sessionId, idleMs);
            closeSafely(state.session, CloseStatus.SESSION_NOT_RELIABLE);
            cleanupSession(sessionId);
            return;
        }

        try {
            state.session.sendMessage(new PingMessage());
        } catch (IOException ex) {
            closeSafely(state.session, CloseStatus.SESSION_NOT_RELIABLE);
            cleanupSession(sessionId);
        }
    }

    private void cleanupSession(String sessionId) {
        SessionState removed = sessions.remove(sessionId);
        if (removed != null) {
            if (removed.authTimeoutTask != null) {
                removed.authTimeoutTask.cancel(false);
            }
            if (removed.heartbeatTask != null) {
                removed.heartbeatTask.cancel(false);
            }
        }
        agentConnectionService.markDisconnected(sessionId);
    }

    private void closeSafely(WebSocketSession session, CloseStatus status) {
        try {
            if (session.isOpen()) {
                session.close(status);
            }
        } catch (IOException ignored) {
            // Best-effort socket close.
        }
    }

    private String generateNonce() {
        byte[] bytes = new byte[NONCE_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String textField(JsonNode root, String fieldName) {
        JsonNode node = root.get(fieldName);
        return (node != null && node.isString()) ? node.asString() : null;
    }

    @Override
    public void destroy() {
        scheduler.shutdownNow();
    }

    private static final class SessionState {
        private final WebSocketSession session;
        private final String nonce;
        private final String challengeId;
        private volatile boolean authenticated;
        private volatile boolean challengeConsumed;
        private volatile Instant lastActivityAt = Instant.now();
        private volatile ScheduledFuture<?> authTimeoutTask;
        private volatile ScheduledFuture<?> heartbeatTask;

        private SessionState(WebSocketSession session, String nonce, String challengeId) {
            this.session = session;
            this.nonce = nonce;
            this.challengeId = challengeId;
        }
    }
}

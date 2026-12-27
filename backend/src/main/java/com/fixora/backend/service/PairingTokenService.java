package com.fixora.backend.service;

import com.fixora.backend.dto.AgentConnectionStatus;
import com.fixora.backend.dto.AgentConnectionState;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Objects;

/**
 * Manages the lifecycle of the local Windows Diagnostic Agent pairing token.
 * Generates a 256-bit token once on first setup, preserves it across restarts,
 * validates candidates in constant time, and supports explicit reset.
 */
@Service
public class PairingTokenService {

    private final PairingTokenStore tokenStore;
    private final AgentConnectionService agentConnectionService;
    private final SecureRandom secureRandom;

    private PairingToken currentToken;

    public PairingTokenService(
            PairingTokenStore tokenStore,
            AgentConnectionService agentConnectionService
    ) {
        this.tokenStore = Objects.requireNonNull(tokenStore, "tokenStore must not be null");
        this.agentConnectionService = Objects.requireNonNull(
                agentConnectionService, "agentConnectionService must not be null"
        );
        this.secureRandom = new SecureRandom();
    }

    @PostConstruct
    public synchronized void initialize() {
        getOrCreateToken();
    }

    public synchronized PairingToken getOrCreateToken() {
        if (currentToken != null) {
            return currentToken;
        }
        currentToken = tokenStore.load().orElseGet(() -> {
            PairingToken generated = generateToken();
            tokenStore.saveNew(generated);
            return generated;
        });
        return currentToken;
    }

    public synchronized boolean validate(String candidateToken) {
        if (candidateToken == null || candidateToken.isBlank()) {
            return false;
        }
        return getOrCreateToken().matches(candidateToken);
    }

    public synchronized PairingToken resetToken() {
        PairingToken newToken = generateToken();
        tokenStore.replace(newToken);
        currentToken = newToken;

        AgentConnectionStatus status = agentConnectionService.getStatus();
        if (status.state() == AgentConnectionState.CONNECTED && status.sessionId() != null) {
            agentConnectionService.markDisconnected(status.sessionId());
        }
        return currentToken;
    }

    private PairingToken generateToken() {
        byte[] randomBytes = new byte[PairingToken.TOKEN_BYTE_LENGTH];
        secureRandom.nextBytes(randomBytes);
        String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        return new PairingToken(encoded);
    }
}

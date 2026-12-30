package com.fixora.agent.auth;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentPairingTokenTest {

    @TempDir
    Path tempDir;

    @Test
    void readsValidTokenAndRedactsToString() throws IOException {
        String raw = randomTokenString();
        Path tokenFile = tempDir.resolve("pairing.token");
        Files.writeString(tokenFile, raw + System.lineSeparator(), StandardCharsets.UTF_8);

        AgentPairingToken token = AgentPairingTokenReader.read(tokenFile);

        assertEquals(raw, token.value());
        assertEquals("AgentPairingToken[REDACTED]", token.toString());
        assertFalse(token.toString().contains(raw));
    }

    @Test
    void failsSafelyOnMissingEmptyOrMalformedTokenFileWithoutCreatingOrOverwriting() throws IOException {
        Path missing = tempDir.resolve("missing.token");
        assertThrows(IllegalStateException.class, () -> AgentPairingTokenReader.read(missing));
        assertFalse(Files.exists(missing));

        Path empty = tempDir.resolve("empty.token");
        Files.writeString(empty, "   ", StandardCharsets.UTF_8);
        assertThrows(IllegalStateException.class, () -> AgentPairingTokenReader.read(empty));

        Path malformed = tempDir.resolve("malformed.token");
        Files.writeString(malformed, "bad-token-content", StandardCharsets.UTF_8);
        assertThrows(IllegalStateException.class, () -> AgentPairingTokenReader.read(malformed));
        assertEquals("bad-token-content", Files.readString(malformed, StandardCharsets.UTF_8));
    }

    @Test
    void computesDeterministicHmacSha256ProofWithoutExposingRawToken() {
        String raw = randomTokenString();
        AgentPairingToken token = new AgentPairingToken(raw);

        String proof1 = AgentChallengeAuthenticator.computeProof(token, "nonce-123", "challenge-1");
        String proof2 = AgentChallengeAuthenticator.computeProof(token, "nonce-123", "challenge-1");
        String differentNonce = AgentChallengeAuthenticator.computeProof(token, "nonce-999", "challenge-1");

        assertEquals(proof1, proof2);
        assertNotEquals(proof1, differentNonce);
        assertNotEquals(raw, proof1);
        assertTrue(proof1.length() == 43);
    }

    private String randomTokenString() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}

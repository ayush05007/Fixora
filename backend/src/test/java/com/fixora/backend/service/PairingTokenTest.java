package com.fixora.backend.service;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PairingTokenTest {

    private static final String VALID_TOKEN = Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(new byte[32]);

    @Test
    void acceptsValid256BitUrlSafeBase64Token() {
        PairingToken token = new PairingToken(VALID_TOKEN);

        assertEquals(43, token.value().length());
        assertEquals(32, Base64.getUrlDecoder().decode(token.value()).length);
        assertTrue(token.matches(VALID_TOKEN));
    }

    @Test
    void toStringNeverExposesSecretValue() {
        PairingToken token = new PairingToken(VALID_TOKEN);

        assertEquals("PairingToken[REDACTED]", token.toString());
        assertFalse(token.toString().contains(VALID_TOKEN));
    }

    @Test
    void rejectsMalformedTokensWithoutLeakingCandidateInMessage() {
        String badCandidate = "not-a-valid-secret-12345";

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> new PairingToken(badCandidate)
        );
        assertFalse(ex.getMessage().contains(badCandidate));
        assertThrows(IllegalArgumentException.class, () -> new PairingToken(null));
        assertThrows(IllegalArgumentException.class, () -> new PairingToken("   "));
    }

    @Test
    void matchesRejectsNullBlankAndTamperedValues() {
        PairingToken token = new PairingToken(VALID_TOKEN);
        String tampered = "B" + VALID_TOKEN.substring(1);

        assertFalse(token.matches(null));
        assertFalse(token.matches(""));
        assertFalse(token.matches("   "));
        assertFalse(token.matches("short"));
        assertFalse(token.matches(tampered));
        assertNotEquals(token, new PairingToken(tampered));
    }
}

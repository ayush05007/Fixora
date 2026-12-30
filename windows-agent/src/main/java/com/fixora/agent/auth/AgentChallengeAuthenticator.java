package com.fixora.agent.auth;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.Objects;

/**
 * Computes HMAC-SHA256 challenge-response proofs matching Fixora backend verification.
 */
public final class AgentChallengeAuthenticator {

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private AgentChallengeAuthenticator() {
    }

    public static String computeProof(AgentPairingToken token, String nonce, String challengeId) {
        Objects.requireNonNull(token, "token must not be null");
        if (nonce == null || nonce.isBlank()) {
            throw new IllegalArgumentException("nonce must not be null or blank");
        }
        if (challengeId == null || challengeId.isBlank()) {
            throw new IllegalArgumentException("challengeId must not be null or blank");
        }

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
}

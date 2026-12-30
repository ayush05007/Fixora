package com.fixora.agent.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Immutable read-only wrapper for the 256-bit local pairing token.
 * Never exposes the secret through {@link #toString()}.
 */
public final class AgentPairingToken {

    public static final int TOKEN_BYTE_LENGTH = 32;
    private static final Pattern URL_SAFE_BASE64_256_BIT = Pattern.compile("^[A-Za-z0-9_-]{43}$");

    private final String value;

    public AgentPairingToken(String value) {
        if (value == null || !isValidFormat(value)) {
            throw new IllegalArgumentException("Invalid pairing token format");
        }
        this.value = value;
    }

    public static boolean isValidFormat(String candidate) {
        if (candidate == null || !URL_SAFE_BASE64_256_BIT.matcher(candidate).matches()) {
            return false;
        }
        try {
            return Base64.getUrlDecoder().decode(candidate).length == TOKEN_BYTE_LENGTH;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    public String value() {
        return value;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof AgentPairingToken other)) {
            return false;
        }
        return MessageDigest.isEqual(
                value.getBytes(StandardCharsets.UTF_8),
                other.value.getBytes(StandardCharsets.UTF_8)
        );
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public String toString() {
        return "AgentPairingToken[REDACTED]";
    }
}

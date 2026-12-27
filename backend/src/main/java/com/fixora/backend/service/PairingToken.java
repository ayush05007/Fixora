package com.fixora.backend.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Immutable wrapper for the 256-bit local pairing token.
 * Intentionally avoids exposing the secret through {@link #toString()}.
 */
public final class PairingToken {

    public static final int TOKEN_BYTE_LENGTH = 32;
    private static final Pattern URL_SAFE_BASE64_256_BIT = Pattern.compile("^[A-Za-z0-9_-]{43}$");

    private final String value;

    public PairingToken(String value) {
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
            byte[] decoded = Base64.getUrlDecoder().decode(candidate);
            return decoded.length == TOKEN_BYTE_LENGTH;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    public String value() {
        return value;
    }

    public boolean matches(String candidate) {
        if (candidate == null || candidate.isBlank()) {
            return false;
        }
        byte[] expectedBytes = value.getBytes(StandardCharsets.UTF_8);
        byte[] candidateBytes = candidate.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expectedBytes, candidateBytes);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof PairingToken other)) {
            return false;
        }
        return matches(other.value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public String toString() {
        return "PairingToken[REDACTED]";
    }
}

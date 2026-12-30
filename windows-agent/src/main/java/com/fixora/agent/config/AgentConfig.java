package com.fixora.agent.config;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Configuration for the local Windows Diagnostic Agent.
 * Restricts WebSocket connections strictly to loopback addresses.
 */
public record AgentConfig(
        URI backendWebSocketUri,
        Path pairingTokenPath,
        long authTimeoutMs
) {
    public static final URI DEFAULT_BACKEND_URI = URI.create("ws://127.0.0.1:8080/ws/agent");
    public static final long DEFAULT_AUTH_TIMEOUT_MS = 5_000L;

    public AgentConfig {
        Objects.requireNonNull(backendWebSocketUri, "backendWebSocketUri must not be null");
        Objects.requireNonNull(pairingTokenPath, "pairingTokenPath must not be null");
        if (authTimeoutMs <= 0) {
            throw new IllegalArgumentException("authTimeoutMs must be positive");
        }
        validateLoopbackWebSocketUri(backendWebSocketUri);
        pairingTokenPath = pairingTokenPath.toAbsolutePath().normalize();
    }

    public static void validateLoopbackWebSocketUri(URI uri) {
        String scheme = uri.getScheme();
        if (!"ws".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("Backend URI must use ws:// scheme for local Agent connection");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Backend URI must specify a loopback host");
        }
        int port = uri.getPort();
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException("Backend URI must specify an explicit port between 1 and 65535");
        }
        if (!"/ws/agent".equals(uri.getPath())) {
            throw new IllegalArgumentException("Backend URI path must be /ws/agent");
        }
        if (uri.getRawQuery() != null || uri.getRawUserInfo() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("Backend URI must not contain query parameters, userinfo, or fragments");
        }
        try {
            InetAddress address = InetAddress.getByName(host);
            if (!address.isLoopbackAddress()) {
                throw new IllegalArgumentException("Backend URI must point to a loopback address (127.0.0.1 / localhost)");
            }
        } catch (UnknownHostException ex) {
            throw new IllegalArgumentException("Unable to resolve backend host", ex);
        }
    }

    public static Path resolveDefaultTokenPath() {
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData == null || localAppData.isBlank()) {
            throw new IllegalStateException("LOCALAPPDATA environment variable is not set");
        }
        return Path.of(localAppData, "Fixora", "pairing.token").toAbsolutePath().normalize();
    }
}

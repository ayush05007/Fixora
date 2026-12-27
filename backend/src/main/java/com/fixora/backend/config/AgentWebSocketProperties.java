package com.fixora.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "fixora.agent.ws")
public record AgentWebSocketProperties(
        long authTimeoutMs,
        long pingIntervalMs,
        long staleTimeoutMs,
        List<String> allowedOrigins
) {
    public static final long DEFAULT_AUTH_TIMEOUT_MS = 5_000L;
    public static final long DEFAULT_PING_INTERVAL_MS = 15_000L;
    public static final long DEFAULT_STALE_TIMEOUT_MS = 45_000L;

    public AgentWebSocketProperties {
        if (authTimeoutMs <= 0) {
            authTimeoutMs = DEFAULT_AUTH_TIMEOUT_MS;
        }
        if (pingIntervalMs <= 0) {
            pingIntervalMs = DEFAULT_PING_INTERVAL_MS;
        }
        if (staleTimeoutMs <= 0) {
            staleTimeoutMs = DEFAULT_STALE_TIMEOUT_MS;
        }
        if (staleTimeoutMs < pingIntervalMs) {
            throw new IllegalArgumentException("staleTimeoutMs must be greater than or equal to pingIntervalMs");
        }
        allowedOrigins = (allowedOrigins == null) ? List.of() : List.copyOf(allowedOrigins);
    }
}

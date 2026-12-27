package com.fixora.backend.config;

import com.fixora.backend.service.AgentConnectionService;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Enforces loopback-only access, explicit Origin checks, no URL query tokens,
 * and single-session availability prior to WebSocket protocol upgrade.
 */
@Component
public class AgentHandshakeInterceptor implements HandshakeInterceptor {

    private final AgentConnectionService agentConnectionService;
    private final AgentWebSocketProperties properties;

    public AgentHandshakeInterceptor(
            AgentConnectionService agentConnectionService,
            AgentWebSocketProperties properties
    ) {
        this.agentConnectionService = Objects.requireNonNull(agentConnectionService);
        this.properties = Objects.requireNonNull(properties);
    }

    @Override
    public boolean beforeHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Map<String, Object> attributes
    ) {
        if (!isLoopbackAddress(request.getRemoteAddress())) {
            response.setStatusCode(HttpStatus.FORBIDDEN);
            return false;
        }

        if (!isAllowedOrigin(request.getHeaders().getOrigin())) {
            response.setStatusCode(HttpStatus.FORBIDDEN);
            return false;
        }

        String query = request.getURI().getRawQuery();
        if (query != null && query.toLowerCase().contains("token=")) {
            response.setStatusCode(HttpStatus.FORBIDDEN);
            return false;
        }

        if (agentConnectionService.isConnected()) {
            response.setStatusCode(HttpStatus.CONFLICT);
            return false;
        }

        return true;
    }

    @Override
    public void afterHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Exception exception
    ) {
        // No post-handshake state mutation; authentication completes inside the WebSocket session.
    }

    private boolean isLoopbackAddress(InetSocketAddress remoteAddress) {
        if (remoteAddress == null) {
            return false;
        }
        InetAddress address = remoteAddress.getAddress();
        return address != null && address.isLoopbackAddress();
    }

    private boolean isAllowedOrigin(String origin) {
        if (origin == null || origin.isBlank()) {
            // Native Windows Agent clients typically omit Origin; authentication is still mandatory.
            return true;
        }
        List<String> allowed = properties.allowedOrigins();
        return allowed.stream().anyMatch(allowedOrigin -> allowedOrigin.equalsIgnoreCase(origin));
    }
}

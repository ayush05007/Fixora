package com.fixora.backend.config;

import com.fixora.backend.service.AgentMessageCodec;
import com.fixora.backend.service.AgentWebSocketHandler;
import jakarta.websocket.server.ServerContainer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.ServletContextInitializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import java.util.Objects;

@Configuration
@EnableWebSocket
@EnableConfigurationProperties(AgentWebSocketProperties.class)
public class WebSocketConfig implements WebSocketConfigurer {

    public static final String AGENT_ENDPOINT = "/ws/agent";

    private final AgentWebSocketHandler agentWebSocketHandler;
    private final AgentHandshakeInterceptor agentHandshakeInterceptor;
    private final AgentWebSocketProperties properties;

    public WebSocketConfig(
            AgentWebSocketHandler agentWebSocketHandler,
            AgentHandshakeInterceptor agentHandshakeInterceptor,
            AgentWebSocketProperties properties
    ) {
        this.agentWebSocketHandler = Objects.requireNonNull(agentWebSocketHandler);
        this.agentHandshakeInterceptor = Objects.requireNonNull(agentHandshakeInterceptor);
        this.properties = Objects.requireNonNull(properties);
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        String[] origins = properties.allowedOrigins().toArray(String[]::new);
        registry.addHandler(agentWebSocketHandler, AGENT_ENDPOINT)
                .addInterceptors(agentHandshakeInterceptor)
                .setAllowedOrigins(origins);
    }

    @Bean
    public ServletContextInitializer webSocketContainerConfigurer() {
        return servletContext -> {
            Object containerAttr = servletContext.getAttribute("jakarta.websocket.server.ServerContainer");
            if (containerAttr instanceof ServerContainer container) {
                container.setDefaultMaxTextMessageBufferSize(AgentMessageCodec.DEFAULT_MAX_MESSAGE_BYTES);
                container.setDefaultMaxSessionIdleTimeout(properties.staleTimeoutMs());
                container.setAsyncSendTimeout(5_000L);
            }
        };
    }
}

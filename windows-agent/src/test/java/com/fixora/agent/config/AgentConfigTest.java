package com.fixora.agent.config;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AgentConfigTest {

    @Test
    void acceptsLoopbackWebSocketUris() {
        Path tokenPath = Path.of("C:\\Users\\Test\\AppData\\Local\\Fixora\\pairing.token");

        AgentConfig ipv4 = new AgentConfig(URI.create("ws://127.0.0.1:8080/ws/agent"), tokenPath, 5000);
        assertEquals("127.0.0.1", ipv4.backendWebSocketUri().getHost());

        AgentConfig localhost = new AgentConfig(URI.create("ws://localhost:8080/ws/agent"), tokenPath, 5000);
        assertEquals("localhost", localhost.backendWebSocketUri().getHost());
    }

    @Test
    void rejectsNonLoopbackAndNonWsUrisAndInvalidPathPortOrQuery() {
        Path tokenPath = Path.of("C:\\Users\\Test\\AppData\\Local\\Fixora\\pairing.token");

        assertThrows(IllegalArgumentException.class, () ->
                new AgentConfig(URI.create("ws://192.168.1.50:8080/ws/agent"), tokenPath, 5000));
        assertThrows(IllegalArgumentException.class, () ->
                new AgentConfig(URI.create("http://127.0.0.1:8080/ws/agent"), tokenPath, 5000));
        assertThrows(IllegalArgumentException.class, () ->
                new AgentConfig(URI.create("ws://127.0.0.1/ws/agent"), tokenPath, 5000));
        assertThrows(IllegalArgumentException.class, () ->
                new AgentConfig(URI.create("ws://127.0.0.1:8080/other"), tokenPath, 5000));
        assertThrows(IllegalArgumentException.class, () ->
                new AgentConfig(URI.create("ws://127.0.0.1:8080/ws/agent?token=abc"), tokenPath, 5000));
        assertThrows(IllegalArgumentException.class, () ->
                new AgentConfig(URI.create("ws://127.0.0.1:8080/ws/agent"), tokenPath, 0));
    }
}

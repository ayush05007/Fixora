package com.fixora.backend.service;

import java.io.IOException;

/**
 * Abstraction for sending serialized protocol messages to an authenticated Agent session.
 */
@FunctionalInterface
public interface AgentSessionSender {

    void sendToSession(String sessionId, String rawJson) throws IOException;
}

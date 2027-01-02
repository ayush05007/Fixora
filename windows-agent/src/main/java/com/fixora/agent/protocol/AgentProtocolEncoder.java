package com.fixora.agent.protocol;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Encodes Agent -> Backend diagnostic protocol envelopes matching backend's AgentMessageCodec.
 */
public final class AgentProtocolEncoder {

    private final JsonMapper jsonMapper;
    private final int maxMessageBytes;

    public AgentProtocolEncoder() {
        this(JsonMapper.builder().build(), AgentProtocolParser.DEFAULT_MAX_MESSAGE_BYTES);
    }

    public AgentProtocolEncoder(JsonMapper jsonMapper, int maxMessageBytes) {
        this.jsonMapper = Objects.requireNonNull(jsonMapper);
        this.maxMessageBytes = maxMessageBytes;
    }

    public String encodeComponentStarted(UUID scanId, DiagnosticComponent component, Instant startedAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("component", component.name());
        payload.put("startedAt", startedAt.toString());
        return encodeEnvelope(AgentMessageType.COMPONENT_STARTED, scanId, startedAt, payload);
    }

    public String encodeComponentCompleted(
            UUID scanId,
            DiagnosticComponent component,
            String summary,
            Map<String, Object> characteristics,
            List<String> evidence,
            Instant completedAt
    ) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("component", component.name());
        payload.put("summary", summary);
        payload.put("characteristics", characteristics);
        payload.put("evidence", evidence == null ? List.of() : evidence);
        payload.put("completedAt", completedAt.toString());
        return encodeEnvelope(AgentMessageType.COMPONENT_COMPLETED, scanId, completedAt, payload);
    }

    public String encodeComponentFailed(
            UUID scanId,
            DiagnosticComponent component,
            String summary,
            Instant completedAt
    ) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("component", component.name());
        payload.put("summary", summary);
        payload.put("completedAt", completedAt.toString());
        return encodeEnvelope(AgentMessageType.COMPONENT_FAILED, scanId, completedAt, payload);
    }

    public String encodeComponentNotSupported(
            UUID scanId,
            DiagnosticComponent component,
            String summary,
            Instant completedAt
    ) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("component", component.name());
        payload.put("summary", summary);
        payload.put("completedAt", completedAt.toString());
        return encodeEnvelope(AgentMessageType.COMPONENT_NOT_SUPPORTED, scanId, completedAt, payload);
    }

    private String encodeEnvelope(
            AgentMessageType type,
            UUID scanId,
            Instant timestamp,
            Map<String, Object> payload
    ) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("type", type.name());
        envelope.put("messageId", UUID.randomUUID().toString());
        envelope.put("scanId", scanId.toString());
        envelope.put("timestamp", timestamp.toString());
        envelope.put("payload", payload);

        try {
            String json = jsonMapper.writeValueAsString(envelope);
            if (json.getBytes(StandardCharsets.UTF_8).length > maxMessageBytes) {
                throw new IllegalArgumentException("Encoded message exceeds maximum allowed size");
            }
            return json;
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to encode protocol message", ex);
        }
    }
}

package com.fixora.backend.service;

import com.fixora.backend.dto.AgentMessageEnvelope;
import com.fixora.backend.dto.AgentMessagePayload;
import com.fixora.backend.dto.AgentMessageType;
import com.fixora.backend.dto.ComponentCompletedPayload;
import com.fixora.backend.dto.ComponentFailedPayload;
import com.fixora.backend.dto.ComponentNotSupportedPayload;
import com.fixora.backend.dto.ComponentProgressPayload;
import com.fixora.backend.dto.ComponentStartedPayload;
import com.fixora.backend.dto.StartScanPayload;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import java.util.UUID;

/**
 * Serializes and validates diagnostic WebSocket protocol messages with strict
 * size limits, envelope checks, UUID/ISO-8601 validation, and payload typing.
 */
@Component
public class AgentMessageCodec {

    public static final int DEFAULT_MAX_MESSAGE_BYTES = 65_536;

    private final JsonMapper jsonMapper;
    private final int maxMessageBytes;

    @Autowired
    public AgentMessageCodec() {
        this(JsonMapper.builder().build(), DEFAULT_MAX_MESSAGE_BYTES);
    }

    public AgentMessageCodec(JsonMapper jsonMapper, int maxMessageBytes) {
        this.jsonMapper = Objects.requireNonNull(jsonMapper, "jsonMapper must not be null");
        if (maxMessageBytes < 256) {
            throw new IllegalArgumentException("maxMessageBytes must be at least 256");
        }
        this.maxMessageBytes = maxMessageBytes;
    }

    public int getMaxMessageBytes() {
        return maxMessageBytes;
    }

    public String encode(AgentMessageEnvelope envelope) {
        Objects.requireNonNull(envelope, "envelope must not be null");
        try {
            String json = jsonMapper.writeValueAsString(envelope);
            if (json.getBytes(StandardCharsets.UTF_8).length > maxMessageBytes) {
                throw new InvalidAgentMessageException("Encoded message exceeds maximum allowed size");
            }
            return json;
        } catch (JacksonException ex) {
            throw new InvalidAgentMessageException("Failed to encode agent message", ex);
        }
    }

    public AgentMessageEnvelope decode(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            throw new InvalidAgentMessageException("Message must not be null or blank");
        }
        if (rawJson.getBytes(StandardCharsets.UTF_8).length > maxMessageBytes) {
            throw new InvalidAgentMessageException("Message exceeds maximum allowed size");
        }

        JsonNode root;
        try {
            root = jsonMapper.readTree(rawJson);
        } catch (JacksonException ex) {
            throw new InvalidAgentMessageException("Malformed JSON message", ex);
        }

        if (root == null || !root.isObject()) {
            throw new InvalidAgentMessageException("Message root must be a JSON object");
        }

        AgentMessageType type = parseType(root);
        UUID messageId = parseUuid(root, "messageId");
        UUID scanId = parseUuid(root, "scanId");
        Instant timestamp = parseTimestamp(root, "timestamp");

        JsonNode payloadNode = root.get("payload");
        if (payloadNode == null || !payloadNode.isObject()) {
            throw new InvalidAgentMessageException("payload must be a JSON object");
        }

        AgentMessagePayload payload = deserializePayload(type, payloadNode);
        try {
            return new AgentMessageEnvelope(type, messageId, scanId, timestamp, payload);
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new InvalidAgentMessageException("Invalid message envelope", ex);
        }
    }

    private AgentMessageType parseType(JsonNode root) {
        JsonNode typeNode = root.get("type");
        if (typeNode == null || !typeNode.isString() || typeNode.asString().isBlank()) {
            throw new InvalidAgentMessageException("Missing or invalid message type");
        }
        AgentMessageType type;
        try {
            type = AgentMessageType.valueOf(typeNode.asString());
        } catch (IllegalArgumentException ex) {
            throw new InvalidAgentMessageException("Unknown message type");
        }
        if (!type.isSupported()) {
            throw new InvalidAgentMessageException("Message type is reserved and not supported: " + type);
        }
        return type;
    }

    private UUID parseUuid(JsonNode root, String fieldName) {
        JsonNode node = root.get(fieldName);
        if (node == null || !node.isString() || node.asString().isBlank()) {
            throw new InvalidAgentMessageException("Missing or invalid UUID field: " + fieldName);
        }
        try {
            return UUID.fromString(node.asString());
        } catch (IllegalArgumentException ex) {
            throw new InvalidAgentMessageException("Invalid UUID format for field: " + fieldName);
        }
    }

    private Instant parseTimestamp(JsonNode root, String fieldName) {
        JsonNode node = root.get(fieldName);
        if (node == null || !node.isString() || node.asString().isBlank()) {
            throw new InvalidAgentMessageException("Missing or invalid ISO-8601 timestamp: " + fieldName);
        }
        try {
            return Instant.parse(node.asString());
        } catch (DateTimeParseException ex) {
            throw new InvalidAgentMessageException("Invalid ISO-8601 timestamp format for field: " + fieldName);
        }
    }

    private AgentMessagePayload deserializePayload(AgentMessageType type, JsonNode payloadNode) {
        Class<? extends AgentMessagePayload> targetClass = switch (type) {
            case START_SCAN -> StartScanPayload.class;
            case COMPONENT_STARTED -> ComponentStartedPayload.class;
            case COMPONENT_PROGRESS -> ComponentProgressPayload.class;
            case COMPONENT_COMPLETED -> ComponentCompletedPayload.class;
            case COMPONENT_FAILED -> ComponentFailedPayload.class;
            case COMPONENT_NOT_SUPPORTED -> ComponentNotSupportedPayload.class;
            case RECHECK_COMPONENT, RUN_ADVANCED_DIAGNOSTIC, VERIFY_FIX ->
                    throw new InvalidAgentMessageException("Message type is reserved and not supported: " + type);
        };

        try {
            return jsonMapper.treeToValue(payloadNode, targetClass);
        } catch (JacksonException | IllegalArgumentException | NullPointerException ex) {
            throw new InvalidAgentMessageException("Invalid payload for message type: " + type, ex);
        }
    }
}

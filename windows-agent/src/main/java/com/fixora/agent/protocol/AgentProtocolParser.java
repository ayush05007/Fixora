package com.fixora.agent.protocol;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Validates and decodes diagnostic protocol messages received from the Fixora backend.
 */
public final class AgentProtocolParser {

    public static final int DEFAULT_MAX_MESSAGE_BYTES = 65_536;

    private final JsonMapper jsonMapper;
    private final int maxMessageBytes;

    public AgentProtocolParser() {
        this(JsonMapper.builder().build(), DEFAULT_MAX_MESSAGE_BYTES);
    }

    public AgentProtocolParser(JsonMapper jsonMapper, int maxMessageBytes) {
        this.jsonMapper = jsonMapper;
        this.maxMessageBytes = maxMessageBytes;
    }

    public int getMaxMessageBytes() {
        return maxMessageBytes;
    }

    public StartScanCommand parseStartScanCommand(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            throw new IllegalArgumentException("Message must not be null or blank");
        }
        if (rawJson.getBytes(StandardCharsets.UTF_8).length > maxMessageBytes) {
            throw new IllegalArgumentException("Message exceeds maximum allowed size");
        }

        JsonNode root;
        try {
            root = jsonMapper.readTree(rawJson);
        } catch (JacksonException ex) {
            throw new IllegalArgumentException("Malformed JSON message", ex);
        }

        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("Message root must be a JSON object");
        }

        AgentMessageType type = parseType(root);
        if (type != AgentMessageType.START_SCAN) {
            throw new IllegalArgumentException("Unsupported incoming command type: " + type);
        }

        UUID messageId = parseUuid(root, "messageId");
        UUID scanId = parseUuid(root, "scanId");
        Instant timestamp = parseTimestamp(root, "timestamp");

        JsonNode payloadNode = root.get("payload");
        if (payloadNode == null || !payloadNode.isObject()) {
            throw new IllegalArgumentException("payload must be a JSON object");
        }

        JsonNode componentsNode = payloadNode.get("components");
        if (componentsNode == null || !componentsNode.isArray() || componentsNode.isEmpty()) {
            throw new IllegalArgumentException("payload.components must be a non-empty array");
        }

        List<DiagnosticComponent> components = new ArrayList<>(componentsNode.size());
        for (JsonNode item : componentsNode) {
            if (item == null || !item.isString() || item.asString().isBlank()) {
                throw new IllegalArgumentException("Diagnostic component must be a valid non-empty string");
            }
            try {
                components.add(DiagnosticComponent.valueOf(item.asString()));
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Unknown diagnostic component: " + item.asString());
            }
        }

        return new StartScanCommand(messageId, scanId, timestamp, components);
    }

    private AgentMessageType parseType(JsonNode root) {
        JsonNode typeNode = root.get("type");
        if (typeNode == null || !typeNode.isString() || typeNode.asString().isBlank()) {
            throw new IllegalArgumentException("Missing or invalid message type");
        }
        AgentMessageType type;
        try {
            type = AgentMessageType.valueOf(typeNode.asString());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown message type");
        }
        if (type.isReserved()) {
            throw new IllegalArgumentException("Reserved command is not supported: " + type);
        }
        return type;
    }

    private UUID parseUuid(JsonNode root, String fieldName) {
        JsonNode node = root.get(fieldName);
        if (node == null || !node.isString() || node.asString().isBlank()) {
            throw new IllegalArgumentException("Missing or invalid UUID field: " + fieldName);
        }
        try {
            return UUID.fromString(node.asString());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid UUID format for field: " + fieldName);
        }
    }

    private Instant parseTimestamp(JsonNode root, String fieldName) {
        JsonNode node = root.get(fieldName);
        if (node == null || !node.isString() || node.asString().isBlank()) {
            throw new IllegalArgumentException("Missing or invalid ISO-8601 timestamp: " + fieldName);
        }
        try {
            return Instant.parse(node.asString());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Invalid ISO-8601 timestamp format for field: " + fieldName);
        }
    }
}

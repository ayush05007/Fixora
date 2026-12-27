package com.fixora.backend.service;

import com.fixora.backend.dto.AgentMessageEnvelope;
import com.fixora.backend.dto.AgentMessagePayload;
import com.fixora.backend.dto.AgentMessageType;
import com.fixora.backend.dto.ComponentCompletedPayload;
import com.fixora.backend.dto.ComponentFailedPayload;
import com.fixora.backend.dto.ComponentNotSupportedPayload;
import com.fixora.backend.dto.ComponentProgressPayload;
import com.fixora.backend.dto.ComponentStartedPayload;
import com.fixora.backend.dto.DiagnosticComponent;
import com.fixora.backend.dto.StartScanPayload;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AgentMessageCodecTest {

    private static final Instant NOW = Instant.parse("2026-12-26T12:00:00Z");
    private final AgentMessageCodec codec = new AgentMessageCodec();

    @Test
    void roundTripsAllSixSupportedMessageTypes() {
        List<AgentMessageEnvelope> envelopes = List.of(
                envelope(AgentMessageType.START_SCAN,
                        new StartScanPayload(List.of(DiagnosticComponent.CPU, DiagnosticComponent.RAM))),
                envelope(AgentMessageType.COMPONENT_STARTED,
                        new ComponentStartedPayload(DiagnosticComponent.CPU, NOW)),
                envelope(AgentMessageType.COMPONENT_PROGRESS,
                        new ComponentProgressPayload(DiagnosticComponent.CPU, 40, "Checking frequency")),
                envelope(AgentMessageType.COMPONENT_COMPLETED,
                        new ComponentCompletedPayload(
                                DiagnosticComponent.CPU,
                                "Completed",
                                Map.of("cores", 8),
                                List.of("Observed 8 cores"),
                                NOW
                        )),
                envelope(AgentMessageType.COMPONENT_FAILED,
                        new ComponentFailedPayload(DiagnosticComponent.GPU, "Failed", NOW)),
                envelope(AgentMessageType.COMPONENT_NOT_SUPPORTED,
                        new ComponentNotSupportedPayload(
                                DiagnosticComponent.BATTERY,
                                "Not supported on this device",
                                NOW
                        ))
        );

        for (AgentMessageEnvelope original : envelopes) {
            String json = codec.encode(original);
            AgentMessageEnvelope decoded = codec.decode(json);
            assertEquals(original, decoded);
        }
    }

    @Test
    void decodeMissingCharacteristicsLeavesNull() {
        String json = """
                {
                  "type": "COMPONENT_COMPLETED",
                  "messageId": "11111111-1111-1111-1111-111111111111",
                  "scanId": "22222222-2222-2222-2222-222222222222",
                  "timestamp": "2026-12-26T12:00:00Z",
                  "payload": {
                    "component": "WINDOWS_HEALTH",
                    "completedAt": "2026-12-26T12:00:05Z"
                  }
                }
                """;

        AgentMessageEnvelope decoded = codec.decode(json);
        ComponentCompletedPayload payload = assertInstanceOf(ComponentCompletedPayload.class, decoded.payload());
        assertEquals("Completed", payload.summary());
        assertNull(payload.characteristics());
        assertEquals(List.of(), payload.evidence());
    }

    @Test
    void rejectsNullBlankMalformedAndOversizedMessages() {
        assertThrows(InvalidAgentMessageException.class, () -> codec.decode(null));
        assertThrows(InvalidAgentMessageException.class, () -> codec.decode("   "));
        assertThrows(InvalidAgentMessageException.class, () -> codec.decode("[]"));
        assertThrows(InvalidAgentMessageException.class, () -> codec.decode("{broken"));

        AgentMessageCodec smallCodec = new AgentMessageCodec(JsonMapper.builder().build(), 256);
        String oversized = "{\"padding\":\"" + "a".repeat(300) + "\"}";
        assertThrows(InvalidAgentMessageException.class, () -> smallCodec.decode(oversized));
    }

    @Test
    void rejectsMissingRequiredEnvelopeFields() {
        assertThrows(InvalidAgentMessageException.class, () -> codec.decode("""
                {"messageId":"11111111-1111-1111-1111-111111111111","scanId":"22222222-2222-2222-2222-222222222222","timestamp":"2026-12-26T12:00:00Z","payload":{"component":"CPU","startedAt":"2026-12-26T12:00:00Z"}}
                """));
        assertThrows(InvalidAgentMessageException.class, () -> codec.decode("""
                {"type":"COMPONENT_STARTED","scanId":"22222222-2222-2222-2222-222222222222","timestamp":"2026-12-26T12:00:00Z","payload":{"component":"CPU","startedAt":"2026-12-26T12:00:00Z"}}
                """));
        assertThrows(InvalidAgentMessageException.class, () -> codec.decode("""
                {"type":"COMPONENT_STARTED","messageId":"11111111-1111-1111-1111-111111111111","timestamp":"2026-12-26T12:00:00Z","payload":{"component":"CPU","startedAt":"2026-12-26T12:00:00Z"}}
                """));
        assertThrows(InvalidAgentMessageException.class, () -> codec.decode("""
                {"type":"COMPONENT_STARTED","messageId":"11111111-1111-1111-1111-111111111111","scanId":"22222222-2222-2222-2222-222222222222","payload":{"component":"CPU","startedAt":"2026-12-26T12:00:00Z"}}
                """));
        assertThrows(InvalidAgentMessageException.class, () -> codec.decode("""
                {"type":"COMPONENT_STARTED","messageId":"11111111-1111-1111-1111-111111111111","scanId":"22222222-2222-2222-2222-222222222222","timestamp":"2026-12-26T12:00:00Z","payload":null}
                """));
    }

    @Test
    void rejectsInvalidUuidsTimestampsComponentNamesAndReservedCommands() {
        assertThrows(InvalidAgentMessageException.class, () -> codec.decode("""
                {"type":"COMPONENT_STARTED","messageId":"not-a-uuid","scanId":"22222222-2222-2222-2222-222222222222","timestamp":"2026-12-26T12:00:00Z","payload":{"component":"CPU","startedAt":"2026-12-26T12:00:00Z"}}
                """));
        assertThrows(InvalidAgentMessageException.class, () -> codec.decode("""
                {"type":"COMPONENT_STARTED","messageId":"11111111-1111-1111-1111-111111111111","scanId":"22222222-2222-2222-2222-222222222222","timestamp":"not-a-timestamp","payload":{"component":"CPU","startedAt":"2026-12-26T12:00:00Z"}}
                """));
        assertThrows(InvalidAgentMessageException.class, () -> codec.decode("""
                {"type":"COMPONENT_STARTED","messageId":"11111111-1111-1111-1111-111111111111","scanId":"22222222-2222-2222-2222-222222222222","timestamp":1766750400,"payload":{"component":"CPU","startedAt":"2026-12-26T12:00:00Z"}}
                """));
        assertThrows(InvalidAgentMessageException.class, () -> codec.decode("""
                {"type":"COMPONENT_STARTED","messageId":"11111111-1111-1111-1111-111111111111","scanId":"22222222-2222-2222-2222-222222222222","timestamp":"2026-12-26T12:00:00Z","payload":{"component":"UNKNOWN_COMPONENT","startedAt":"2026-12-26T12:00:00Z"}}
                """));
        assertThrows(InvalidAgentMessageException.class, () -> codec.decode("""
                {"type":"START_SCAN","messageId":"11111111-1111-1111-1111-111111111111","scanId":"22222222-2222-2222-2222-222222222222","timestamp":"2026-12-26T12:00:00Z","payload":{"components":["CPU","CPU"]}}
                """));
        assertThrows(InvalidAgentMessageException.class, () -> codec.decode("""
                {"type":"RECHECK_COMPONENT","messageId":"11111111-1111-1111-1111-111111111111","scanId":"22222222-2222-2222-2222-222222222222","timestamp":"2026-12-26T12:00:00Z","payload":{"component":"CPU"}}
                """));
    }

    private AgentMessageEnvelope envelope(AgentMessageType type, AgentMessagePayload payload) {
        return new AgentMessageEnvelope(type, UUID.randomUUID(), UUID.randomUUID(), NOW, payload);
    }
}

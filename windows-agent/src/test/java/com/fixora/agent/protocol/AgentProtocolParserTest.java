package com.fixora.agent.protocol;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AgentProtocolParserTest {

    private final AgentProtocolParser parser = new AgentProtocolParser();

    @Test
    void parsesValidStartScanCommand() {
        UUID messageId = UUID.randomUUID();
        UUID scanId = UUID.randomUUID();
        String json = """
                {
                  "type": "START_SCAN",
                  "messageId": "%s",
                  "scanId": "%s",
                  "timestamp": "2026-12-30T17:00:00Z",
                  "payload": {
                    "components": ["CPU", "RAM", "STORAGE", "GPU", "BATTERY", "WINDOWS_HEALTH"]
                  }
                }
                """.formatted(messageId, scanId);

        StartScanCommand command = parser.parseStartScanCommand(json);

        assertEquals(messageId, command.messageId());
        assertEquals(scanId, command.scanId());
        assertEquals(6, command.components().size());
        assertEquals(List.of(
                DiagnosticComponent.CPU,
                DiagnosticComponent.RAM,
                DiagnosticComponent.STORAGE,
                DiagnosticComponent.GPU,
                DiagnosticComponent.BATTERY,
                DiagnosticComponent.WINDOWS_HEALTH
        ), command.components());
    }

    @Test
    void rejectsMalformedReservedUnsupportedAndInvalidCommands() {
        assertThrows(IllegalArgumentException.class, () -> parser.parseStartScanCommand(null));
        assertThrows(IllegalArgumentException.class, () -> parser.parseStartScanCommand("{broken"));

        // Reserved command
        assertThrows(IllegalArgumentException.class, () -> parser.parseStartScanCommand("""
                {"type":"RECHECK_COMPONENT","messageId":"11111111-1111-1111-1111-111111111111","scanId":"22222222-2222-2222-2222-222222222222","timestamp":"2026-12-30T17:00:00Z","payload":{"components":["CPU"]}}
                """));

        // Agent-to-Backend type is not a valid incoming command
        assertThrows(IllegalArgumentException.class, () -> parser.parseStartScanCommand("""
                {"type":"COMPONENT_STARTED","messageId":"11111111-1111-1111-1111-111111111111","scanId":"22222222-2222-2222-2222-222222222222","timestamp":"2026-12-30T17:00:00Z","payload":{"component":"CPU"}}
                """));

        // Invalid UUID / timestamp / component / duplicate / empty
        assertThrows(IllegalArgumentException.class, () -> parser.parseStartScanCommand("""
                {"type":"START_SCAN","messageId":"bad","scanId":"22222222-2222-2222-2222-222222222222","timestamp":"2026-12-30T17:00:00Z","payload":{"components":["CPU"]}}
                """));
        assertThrows(IllegalArgumentException.class, () -> parser.parseStartScanCommand("""
                {"type":"START_SCAN","messageId":"11111111-1111-1111-1111-111111111111","scanId":"22222222-2222-2222-2222-222222222222","timestamp":"not-iso","payload":{"components":["CPU"]}}
                """));
        assertThrows(IllegalArgumentException.class, () -> parser.parseStartScanCommand("""
                {"type":"START_SCAN","messageId":"11111111-1111-1111-1111-111111111111","scanId":"22222222-2222-2222-2222-222222222222","timestamp":"2026-12-30T17:00:00Z","payload":{"components":["UNKNOWN"]}}
                """));
        assertThrows(IllegalArgumentException.class, () -> parser.parseStartScanCommand("""
                {"type":"START_SCAN","messageId":"11111111-1111-1111-1111-111111111111","scanId":"22222222-2222-2222-2222-222222222222","timestamp":"2026-12-30T17:00:00Z","payload":{"components":["CPU","CPU"]}}
                """));
        assertThrows(IllegalArgumentException.class, () -> parser.parseStartScanCommand("""
                {"type":"START_SCAN","messageId":"11111111-1111-1111-1111-111111111111","scanId":"22222222-2222-2222-2222-222222222222","timestamp":"2026-12-30T17:00:00Z","payload":{"components":[]}}
                """));

        // Oversized message
        AgentProtocolParser smallParser = new AgentProtocolParser(JsonMapper.builder().build(), 128);
        assertThrows(IllegalArgumentException.class, () -> smallParser.parseStartScanCommand("{\"a\":\"" + "x".repeat(200) + "\"}"));
    }
}

package com.fixora.agent.diagnostics;

import com.fixora.agent.protocol.AgentProtocolEncoder;
import com.fixora.agent.protocol.DiagnosticComponent;
import com.fixora.agent.protocol.StartScanCommand;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RamScanRunnerTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void emitsStartedAndCompletedForValidRamMetrics() {
        List<String> sent = new ArrayList<>();
        long total = 16_000_000_000L;
        long used = 8_000_000_000L;
        long available = 8_000_000_000L;

        RamScanRunner runner = new RamScanRunner(
                () -> new RamMetrics(total, used, available, 50.0),
                new AgentProtocolEncoder(),
                sent::add
        );

        UUID scanId = UUID.randomUUID();
        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), scanId, Instant.now(), List.of(DiagnosticComponent.RAM)
        ));

        assertEquals(2, sent.size());
        JsonNode started = jsonMapper.readTree(sent.get(0));
        assertEquals("COMPONENT_STARTED", started.get("type").asString());
        assertEquals("RAM", started.get("payload").get("component").asString());
        assertEquals(scanId.toString(), started.get("scanId").asString());

        JsonNode completed = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_COMPLETED", completed.get("type").asString());
        assertEquals(scanId.toString(), completed.get("scanId").asString());
        JsonNode chars = completed.get("payload").get("characteristics");
        assertEquals(total, chars.get("totalMemoryBytes").asLong());
        assertEquals(used, chars.get("usedMemoryBytes").asLong());
        assertEquals(available, chars.get("availableMemoryBytes").asLong());
        assertEquals(50.0, chars.get("memoryUsagePercent").asDouble());
        assertFalse(chars.has("ramSpeed"));
    }

    @Test
    void emitsNotSupportedWhenAllRamMetricsAreUnavailable() {
        List<String> sent = new ArrayList<>();
        RamScanRunner runner = new RamScanRunner(
                () -> new RamMetrics(null, null, null, null),
                new AgentProtocolEncoder(),
                sent::add
        );

        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.RAM)
        ));

        assertEquals(2, sent.size());
        JsonNode notSupported = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_NOT_SUPPORTED", notSupported.get("type").asString());
        assertEquals("Not supported on this device", notSupported.get("payload").get("summary").asString());
    }

    @Test
    void emitsFailedWhenCollectorThrows() {
        List<String> sent = new ArrayList<>();
        RamScanRunner runner = new RamScanRunner(
                () -> {
                    throw new IllegalStateException("Memory query failed");
                },
                new AgentProtocolEncoder(),
                sent::add
        );

        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.RAM)
        ));

        assertEquals(2, sent.size());
        JsonNode failed = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_FAILED", failed.get("type").asString());
        assertEquals("Failed", failed.get("payload").get("summary").asString());
    }

    @Test
    void ignoresNonRamScanCommands() {
        List<String> sent = new ArrayList<>();
        RamScanRunner runner = new RamScanRunner(
                () -> new RamMetrics(1000L, 500L, 500L, 50.0),
                new AgentProtocolEncoder(),
                sent::add
        );

        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.CPU)
        ));

        assertTrue(sent.isEmpty());
    }

    @Test
    void emitsCompletedWithPartialUnsupportedMetricsWithoutFabricating() {
        List<String> sent = new ArrayList<>();
        long total = 16_000_000_000L;
        RamScanRunner runner = new RamScanRunner(
                () -> new RamMetrics(total, null, null, null),
                new AgentProtocolEncoder(),
                sent::add
        );

        UUID scanId = UUID.randomUUID();
        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), scanId, Instant.now(), List.of(DiagnosticComponent.RAM)
        ));

        assertEquals(2, sent.size());
        JsonNode completed = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_COMPLETED", completed.get("type").asString());
        JsonNode chars = completed.get("payload").get("characteristics");
        assertEquals(total, chars.get("totalMemoryBytes").asLong());
        assertTrue(chars.get("usedMemoryBytes").isNull());
        assertTrue(chars.get("availableMemoryBytes").isNull());
        assertTrue(chars.get("memoryUsagePercent").isNull());
    }
}

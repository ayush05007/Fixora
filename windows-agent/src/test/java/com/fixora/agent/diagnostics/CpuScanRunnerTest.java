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

class CpuScanRunnerTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void emitsStartedAndCompletedForValidCpuMetrics() {
        List<String> sent = new ArrayList<>();
        CpuScanRunner runner = new CpuScanRunner(
                () -> new CpuMetrics("Intel Core i7", 18.5, 8, 16),
                new AgentProtocolEncoder(),
                sent::add
        );

        UUID scanId = UUID.randomUUID();
        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), scanId, Instant.now(), List.of(DiagnosticComponent.CPU)
        ));

        assertEquals(2, sent.size());
        JsonNode started = jsonMapper.readTree(sent.get(0));
        assertEquals("COMPONENT_STARTED", started.get("type").asString());
        assertEquals(scanId.toString(), started.get("scanId").asString());

        JsonNode completed = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_COMPLETED", completed.get("type").asString());
        assertEquals(scanId.toString(), completed.get("scanId").asString());
        JsonNode chars = completed.get("payload").get("characteristics");
        assertEquals("Intel Core i7", chars.get("processorName").asString());
        assertEquals(18.5, chars.get("cpuUtilizationPercent").asDouble());
        assertEquals(8, chars.get("physicalCores").asInt());
        assertEquals(16, chars.get("logicalProcessors").asInt());
        assertFalse(chars.has("temperature"));
        assertFalse(chars.has("clockSpeed"));
    }

    @Test
    void emitsNotSupportedWhenAllCpuMetricsAreUnavailable() {
        List<String> sent = new ArrayList<>();
        CpuScanRunner runner = new CpuScanRunner(
                () -> new CpuMetrics(null, null, null, null),
                new AgentProtocolEncoder(),
                sent::add
        );

        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.CPU)
        ));

        assertEquals(2, sent.size());
        JsonNode notSupported = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_NOT_SUPPORTED", notSupported.get("type").asString());
        assertEquals("Not supported on this device", notSupported.get("payload").get("summary").asString());
    }

    @Test
    void emitsFailedWhenCollectorThrows() {
        List<String> sent = new ArrayList<>();
        CpuScanRunner runner = new CpuScanRunner(
                () -> {
                    throw new IllegalStateException("Hardware query failed");
                },
                new AgentProtocolEncoder(),
                sent::add
        );

        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.CPU)
        ));

        assertEquals(2, sent.size());
        JsonNode failed = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_FAILED", failed.get("type").asString());
        assertEquals("Failed", failed.get("payload").get("summary").asString());
    }

    @Test
    void ignoresNonCpuScanCommands() {
        List<String> sent = new ArrayList<>();
        CpuScanRunner runner = new CpuScanRunner(
                () -> new CpuMetrics("CPU", 10.0, 4, 8),
                new AgentProtocolEncoder(),
                sent::add
        );

        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.RAM)
        ));

        assertTrue(sent.isEmpty());
    }
}

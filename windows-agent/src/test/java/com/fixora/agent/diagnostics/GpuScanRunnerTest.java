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
import static org.junit.jupiter.api.Assertions.assertTrue;

class GpuScanRunnerTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void emitsStartedAndCompletedWithPartialUnsupportedGpuMetrics() {
        List<String> sent = new ArrayList<>();
        GpuScanRunner runner = new GpuScanRunner(
                () -> new GpuMetrics("NVIDIA GeForce RTX 3060", "NVIDIA", null, 6_442_450_944L, null),
                new AgentProtocolEncoder(),
                sent::add
        );

        UUID scanId = UUID.randomUUID();
        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), scanId, Instant.now(), List.of(DiagnosticComponent.GPU)
        ));

        assertEquals(2, sent.size());
        JsonNode started = jsonMapper.readTree(sent.get(0));
        assertEquals("COMPONENT_STARTED", started.get("type").asString());
        assertEquals("GPU", started.get("payload").get("component").asString());

        JsonNode completed = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_COMPLETED", completed.get("type").asString());
        assertEquals(scanId.toString(), completed.get("scanId").asString());
        JsonNode chars = completed.get("payload").get("characteristics");
        assertEquals("NVIDIA GeForce RTX 3060", chars.get("gpuName").asString());
        assertEquals("NVIDIA", chars.get("manufacturer").asString());
        assertTrue(chars.get("gpuUtilizationPercent").isNull());
        assertEquals(6_442_450_944L, chars.get("dedicatedMemoryBytes").asLong());
        assertTrue(chars.get("sharedMemoryBytes").isNull());
    }

    @Test
    void emitsNotSupportedWhenAllGpuMetricsAreUnavailable() {
        List<String> sent = new ArrayList<>();
        GpuScanRunner runner = new GpuScanRunner(
                () -> new GpuMetrics(null, null, null, null, null),
                new AgentProtocolEncoder(),
                sent::add
        );

        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.GPU)
        ));

        assertEquals(2, sent.size());
        JsonNode notSupported = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_NOT_SUPPORTED", notSupported.get("type").asString());
        assertEquals("Not supported on this device", notSupported.get("payload").get("summary").asString());
    }

    @Test
    void emitsFailedWhenCollectorThrows() {
        List<String> sent = new ArrayList<>();
        GpuScanRunner runner = new GpuScanRunner(
                () -> {
                    throw new IllegalStateException("GPU query failed");
                },
                new AgentProtocolEncoder(),
                sent::add
        );

        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.GPU)
        ));

        assertEquals(2, sent.size());
        JsonNode failed = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_FAILED", failed.get("type").asString());
        assertEquals("Failed", failed.get("payload").get("summary").asString());
    }

    @Test
    void routesGpuOnlyCpuOnlyRamOnlyAndComprehensiveCommandsCleanly() {
        List<String> sent = new ArrayList<>();
        AgentProtocolEncoder encoder = new AgentProtocolEncoder();

        CpuScanRunner cpuRunner = new CpuScanRunner(() -> new CpuMetrics("CPU", 10.0, 4, 8), encoder, sent::add);
        RamScanRunner ramRunner = new RamScanRunner(() -> new RamMetrics(1000L, 400L, 600L, 40.0), encoder, sent::add);
        GpuScanRunner gpuRunner = new GpuScanRunner(() -> new GpuMetrics("GPU", "Vendor", null, 1024L, null), encoder, sent::add);

        // GPU-only
        StartScanCommand gpuOnly = new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.GPU)
        );
        cpuRunner.handleStartScan(gpuOnly);
        ramRunner.handleStartScan(gpuOnly);
        gpuRunner.handleStartScan(gpuOnly);
        assertEquals(2, sent.size());
        assertEquals("GPU", jsonMapper.readTree(sent.get(1)).get("payload").get("component").asString());

        // CPU-only
        sent.clear();
        StartScanCommand cpuOnly = new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.CPU)
        );
        cpuRunner.handleStartScan(cpuOnly);
        ramRunner.handleStartScan(cpuOnly);
        gpuRunner.handleStartScan(cpuOnly);
        assertEquals(2, sent.size());
        assertEquals("CPU", jsonMapper.readTree(sent.get(1)).get("payload").get("component").asString());

        // RAM-only
        sent.clear();
        StartScanCommand ramOnly = new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.RAM)
        );
        cpuRunner.handleStartScan(ramOnly);
        ramRunner.handleStartScan(ramOnly);
        gpuRunner.handleStartScan(ramOnly);
        assertEquals(2, sent.size());
        assertEquals("RAM", jsonMapper.readTree(sent.get(1)).get("payload").get("component").asString());

        // Comprehensive (all 6) runs CPU, RAM, and GPU
        sent.clear();
        StartScanCommand comprehensive = new StartScanCommand(
                UUID.randomUUID(),
                UUID.randomUUID(),
                Instant.now(),
                List.of(DiagnosticComponent.values())
        );
        cpuRunner.handleStartScan(comprehensive);
        ramRunner.handleStartScan(comprehensive);
        gpuRunner.handleStartScan(comprehensive);
        assertEquals(6, sent.size());
    }
}

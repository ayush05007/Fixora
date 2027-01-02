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

class StorageScanRunnerTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void emitsStartedAndCompletedForMultipleDrivesWithUnsupportedHealth() {
        List<String> sent = new ArrayList<>();
        StorageMetrics sample = new StorageMetrics(List.of(
                new StorageDriveMetrics("C:", "SSD", 500_000_000_000L, 250_000_000_000L, 50.0, 250_000_000_000L, null),
                new StorageDriveMetrics("D:", null, 1_000_000_000_000L, 250_000_000_000L, 25.0, 750_000_000_000L, null)
        ));

        StorageScanRunner runner = new StorageScanRunner(() -> sample, new AgentProtocolEncoder(), sent::add);
        UUID scanId = UUID.randomUUID();

        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), scanId, Instant.now(), List.of(DiagnosticComponent.STORAGE)
        ));

        assertEquals(2, sent.size());
        JsonNode started = jsonMapper.readTree(sent.get(0));
        assertEquals("COMPONENT_STARTED", started.get("type").asString());
        assertEquals("STORAGE", started.get("payload").get("component").asString());

        JsonNode completed = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_COMPLETED", completed.get("type").asString());
        assertEquals(scanId.toString(), completed.get("scanId").asString());
        JsonNode drives = completed.get("payload").get("characteristics").get("drives");
        assertEquals(2, drives.size());
        assertEquals("C:", drives.get(0).get("driveName").asString());
        assertEquals("SSD", drives.get(0).get("driveType").asString());
        assertTrue(drives.get(0).get("healthStatus").isNull());
        assertEquals("D:", drives.get(1).get("driveName").asString());
        assertTrue(drives.get(1).get("driveType").isNull());
    }

    @Test
    void emitsNotSupportedWhenNoDrivesDetected() {
        List<String> sent = new ArrayList<>();
        StorageScanRunner runner = new StorageScanRunner(
                () -> new StorageMetrics(List.of()),
                new AgentProtocolEncoder(),
                sent::add
        );

        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.STORAGE)
        ));

        assertEquals(2, sent.size());
        JsonNode notSupported = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_NOT_SUPPORTED", notSupported.get("type").asString());
        assertEquals("Not supported on this device", notSupported.get("payload").get("summary").asString());
    }

    @Test
    void emitsFailedWhenCollectorThrows() {
        List<String> sent = new ArrayList<>();
        StorageScanRunner runner = new StorageScanRunner(
                () -> {
                    throw new IllegalStateException("Storage query failed");
                },
                new AgentProtocolEncoder(),
                sent::add
        );

        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.STORAGE)
        ));

        assertEquals(2, sent.size());
        JsonNode failed = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_FAILED", failed.get("type").asString());
        assertEquals("Failed", failed.get("payload").get("summary").asString());
    }

    @Test
    void routesCpuOnlyRamOnlyGpuOnlyStorageOnlyAndComprehensiveCommandsCleanly() {
        List<String> sent = new ArrayList<>();
        AgentProtocolEncoder encoder = new AgentProtocolEncoder();

        CpuScanRunner cpuRunner = new CpuScanRunner(() -> new CpuMetrics("CPU", 10.0, 4, 8), encoder, sent::add);
        RamScanRunner ramRunner = new RamScanRunner(() -> new RamMetrics(1000L, 400L, 600L, 40.0), encoder, sent::add);
        GpuScanRunner gpuRunner = new GpuScanRunner(() -> new GpuMetrics("GPU", "Vendor", null, 1024L, null), encoder, sent::add);
        StorageScanRunner storageRunner = new StorageScanRunner(
                () -> new StorageMetrics(List.of(new StorageDriveMetrics("C:", "SSD", 1000L, 500L, 50.0, 500L, null))),
                encoder,
                sent::add
        );

        for (DiagnosticComponent single : List.of(
                DiagnosticComponent.CPU,
                DiagnosticComponent.RAM,
                DiagnosticComponent.GPU,
                DiagnosticComponent.STORAGE
        )) {
            sent.clear();
            StartScanCommand cmd = new StartScanCommand(UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(single));
            cpuRunner.handleStartScan(cmd);
            ramRunner.handleStartScan(cmd);
            gpuRunner.handleStartScan(cmd);
            storageRunner.handleStartScan(cmd);
            assertEquals(2, sent.size());
            assertEquals(single.name(), jsonMapper.readTree(sent.get(1)).get("payload").get("component").asString());
        }

        sent.clear();
        StartScanCommand comprehensive = new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.values())
        );
        cpuRunner.handleStartScan(comprehensive);
        ramRunner.handleStartScan(comprehensive);
        gpuRunner.handleStartScan(comprehensive);
        storageRunner.handleStartScan(comprehensive);
        assertEquals(8, sent.size());
    }
}

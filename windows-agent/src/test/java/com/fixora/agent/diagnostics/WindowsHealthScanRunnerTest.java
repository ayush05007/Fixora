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

class WindowsHealthScanRunnerTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void emitsStartedAndCompletedWithPartialUnsupportedMetrics() {
        List<String> sent = new ArrayList<>();
        WindowsHealthScanRunner runner = new WindowsHealthScanRunner(
                () -> new WindowsHealthMetrics("11", "26100", 7200L, 7, 1, 0, 0, null),
                new AgentProtocolEncoder(),
                sent::add
        );

        UUID scanId = UUID.randomUUID();
        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), scanId, Instant.now(), List.of(DiagnosticComponent.WINDOWS_HEALTH)
        ));

        assertEquals(2, sent.size());
        JsonNode started = jsonMapper.readTree(sent.get(0));
        assertEquals("COMPONENT_STARTED", started.get("type").asString());
        assertEquals("WINDOWS_HEALTH", started.get("payload").get("component").asString());

        JsonNode completed = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_COMPLETED", completed.get("type").asString());
        assertEquals(scanId.toString(), completed.get("scanId").asString());
        JsonNode chars = completed.get("payload").get("characteristics");
        assertEquals("11", chars.get("windowsVersion").asString());
        assertEquals("26100", chars.get("buildNumber").asString());
        assertEquals(7200L, chars.get("systemUptimeSeconds").asLong());
        assertEquals(1, chars.get("recentCriticalErrors").asInt());
        assertEquals(0, chars.get("recentUnexpectedShutdowns").asInt());
        assertEquals(0, chars.get("recentBsodEvents").asInt());
        assertTrue(chars.get("pendingUpdatesCount").isNull());
    }

    @Test
    void emitsNotSupportedWhenAllMetricsAreUnavailable() {
        List<String> sent = new ArrayList<>();
        WindowsHealthScanRunner runner = new WindowsHealthScanRunner(
                () -> new WindowsHealthMetrics(null, null, null, 7, null, null, null, null),
                new AgentProtocolEncoder(),
                sent::add
        );

        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.WINDOWS_HEALTH)
        ));

        assertEquals(2, sent.size());
        JsonNode notSupported = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_NOT_SUPPORTED", notSupported.get("type").asString());
        assertEquals("Not supported on this device", notSupported.get("payload").get("summary").asString());
    }

    @Test
    void emitsFailedWhenCollectorThrows() {
        List<String> sent = new ArrayList<>();
        WindowsHealthScanRunner runner = new WindowsHealthScanRunner(
                () -> {
                    throw new IllegalStateException("Windows Health query failed");
                },
                new AgentProtocolEncoder(),
                sent::add
        );

        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.WINDOWS_HEALTH)
        ));

        assertEquals(2, sent.size());
        JsonNode failed = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_FAILED", failed.get("type").asString());
        assertEquals("Failed", failed.get("payload").get("summary").asString());
    }

    @Test
    void routesWindowsHealthOnlyAndFullSixCategoryComprehensiveScanCleanly() {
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
        BatteryScanRunner batteryRunner = new BatteryScanRunner(
                () -> new BatteryMetrics(75.0, "CHARGING", 90.0, 50_000L, 45_000L),
                encoder,
                sent::add
        );
        WindowsHealthScanRunner healthRunner = new WindowsHealthScanRunner(
                () -> new WindowsHealthMetrics("11", "26100", 1200L, 7, 0, 0, 0, null),
                encoder,
                sent::add
        );

        StartScanCommand healthOnly = new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.WINDOWS_HEALTH)
        );
        cpuRunner.handleStartScan(healthOnly);
        ramRunner.handleStartScan(healthOnly);
        gpuRunner.handleStartScan(healthOnly);
        storageRunner.handleStartScan(healthOnly);
        batteryRunner.handleStartScan(healthOnly);
        healthRunner.handleStartScan(healthOnly);
        assertEquals(2, sent.size());
        assertEquals("WINDOWS_HEALTH", jsonMapper.readTree(sent.get(1)).get("payload").get("component").asString());

        sent.clear();
        StartScanCommand comprehensive = new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.values())
        );
        cpuRunner.handleStartScan(comprehensive);
        ramRunner.handleStartScan(comprehensive);
        gpuRunner.handleStartScan(comprehensive);
        storageRunner.handleStartScan(comprehensive);
        batteryRunner.handleStartScan(comprehensive);
        healthRunner.handleStartScan(comprehensive);
        assertEquals(12, sent.size());
    }
}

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

class BatteryScanRunnerTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void emitsStartedAndCompletedForChargingAndDischargingBatteries() {
        List<String> sent = new ArrayList<>();
        BatteryScanRunner chargingRunner = new BatteryScanRunner(
                () -> new BatteryMetrics(82.0, "CHARGING", 90.0, 50_000L, 45_000L),
                new AgentProtocolEncoder(),
                sent::add
        );

        UUID scanId = UUID.randomUUID();
        chargingRunner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), scanId, Instant.now(), List.of(DiagnosticComponent.BATTERY)
        ));

        assertEquals(2, sent.size());
        JsonNode started = jsonMapper.readTree(sent.get(0));
        assertEquals("COMPONENT_STARTED", started.get("type").asString());
        assertEquals("BATTERY", started.get("payload").get("component").asString());

        JsonNode completed = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_COMPLETED", completed.get("type").asString());
        assertEquals(scanId.toString(), completed.get("scanId").asString());
        JsonNode chars = completed.get("payload").get("characteristics");
        assertEquals(82.0, chars.get("batteryPercentage").asDouble());
        assertEquals("CHARGING", chars.get("chargingStatus").asString());
        assertEquals(90.0, chars.get("batteryHealthPercent").asDouble());
        assertEquals(50_000L, chars.get("designCapacity").asLong());
        assertEquals(45_000L, chars.get("fullChargeCapacity").asLong());
        assertFalse(chars.has("cycleCount"));

        sent.clear();
        BatteryScanRunner dischargingRunner = new BatteryScanRunner(
                () -> new BatteryMetrics(40.0, "DISCHARGING", null, null, null),
                new AgentProtocolEncoder(),
                sent::add
        );
        dischargingRunner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.BATTERY)
        ));
        JsonNode dischargingChars = jsonMapper.readTree(sent.get(1)).get("payload").get("characteristics");
        assertEquals("DISCHARGING", dischargingChars.get("chargingStatus").asString());
        assertTrue(dischargingChars.get("batteryHealthPercent").isNull());
    }

    @Test
    void emitsNotSupportedWhenNoBatteryDetected() {
        List<String> sent = new ArrayList<>();
        BatteryScanRunner runner = new BatteryScanRunner(
                () -> new BatteryMetrics(null, null, null, null, null),
                new AgentProtocolEncoder(),
                sent::add
        );

        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.BATTERY)
        ));

        assertEquals(2, sent.size());
        JsonNode notSupported = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_NOT_SUPPORTED", notSupported.get("type").asString());
        assertEquals("Not supported on this device", notSupported.get("payload").get("summary").asString());
    }

    @Test
    void emitsFailedWhenCollectorThrows() {
        List<String> sent = new ArrayList<>();
        BatteryScanRunner runner = new BatteryScanRunner(
                () -> {
                    throw new IllegalStateException("Battery query failed");
                },
                new AgentProtocolEncoder(),
                sent::add
        );

        runner.handleStartScan(new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.BATTERY)
        ));

        assertEquals(2, sent.size());
        JsonNode failed = jsonMapper.readTree(sent.get(1));
        assertEquals("COMPONENT_FAILED", failed.get("type").asString());
        assertEquals("Failed", failed.get("payload").get("summary").asString());
    }

    @Test
    void routesBatteryOnlyAndComprehensiveCommandsCleanly() {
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

        StartScanCommand batteryOnly = new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.BATTERY)
        );
        cpuRunner.handleStartScan(batteryOnly);
        ramRunner.handleStartScan(batteryOnly);
        gpuRunner.handleStartScan(batteryOnly);
        storageRunner.handleStartScan(batteryOnly);
        batteryRunner.handleStartScan(batteryOnly);
        assertEquals(2, sent.size());
        assertEquals("BATTERY", jsonMapper.readTree(sent.get(1)).get("payload").get("component").asString());

        sent.clear();
        StartScanCommand comprehensive = new StartScanCommand(
                UUID.randomUUID(), UUID.randomUUID(), Instant.now(), List.of(DiagnosticComponent.values())
        );
        cpuRunner.handleStartScan(comprehensive);
        ramRunner.handleStartScan(comprehensive);
        gpuRunner.handleStartScan(comprehensive);
        storageRunner.handleStartScan(comprehensive);
        batteryRunner.handleStartScan(comprehensive);
        assertEquals(10, sent.size());
    }
}

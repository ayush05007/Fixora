package com.fixora.agent.diagnostics;

import org.junit.jupiter.api.Test;
import oshi.hardware.PowerSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OshiBatteryDiagnosticCollectorTest {

    @Test
    void collectsValidOrExplicitlyEmptyBatteryMetricsOnCurrentDevice() {
        OshiBatteryDiagnosticCollector collector = new OshiBatteryDiagnosticCollector();
        BatteryMetrics metrics = collector.collectBatteryMetrics();

        if (metrics.hasAnyMetric()) {
            if (metrics.batteryPercentage() != null) {
                assertTrue(metrics.batteryPercentage() >= 0.0 && metrics.batteryPercentage() <= 100.0);
            }
            if (metrics.batteryHealthPercent() != null) {
                assertTrue(metrics.batteryHealthPercent() >= 0.0 && metrics.batteryHealthPercent() <= 100.0);
            }
        } else {
            assertEquals(new BatteryMetrics(null, null, null, null, null), metrics);
        }
    }

    @Test
    void handlesDesktopWithoutBatteryExplicitly() {
        OshiBatteryDiagnosticCollector desktopCollector = new OshiBatteryDiagnosticCollector(List::<PowerSource>of);
        BatteryMetrics metrics = desktopCollector.collectBatteryMetrics();

        assertFalse(metrics.hasAnyMetric());
    }
}

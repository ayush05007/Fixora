package com.fixora.agent.diagnostics;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BatteryMetricsTest {

    @Test
    void acceptsValidChargingDischargingAndPartialUnsupportedMetrics() {
        BatteryMetrics charging = new BatteryMetrics(78.5, "CHARGING", 85.0, 50_000L, 42_500L);
        assertTrue(charging.hasAnyMetric());
        Map<String, Object> map = charging.toCharacteristicsMap();
        assertEquals(5, map.size());
        assertFalse(map.containsKey("cycleCount"));

        BatteryMetrics discharging = new BatteryMetrics(42.0, "DISCHARGING", null, 50_000L, null);
        assertTrue(discharging.hasAnyMetric());
        assertNull(discharging.toCharacteristicsMap().get("batteryHealthPercent"));

        BatteryMetrics empty = new BatteryMetrics(null, null, null, null, null);
        assertFalse(empty.hasAnyMetric());
    }

    @Test
    void rejectsInvalidAndInconsistentBatteryValues() {
        assertThrows(IllegalArgumentException.class, () -> new BatteryMetrics(-0.1, "CHARGING", null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new BatteryMetrics(100.1, "CHARGING", null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new BatteryMetrics(Double.NaN, "CHARGING", null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new BatteryMetrics(50.0, "UNKNOWN", null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new BatteryMetrics(50.0, "CHARGING", null, 0L, 40_000L));
        assertThrows(IllegalArgumentException.class, () -> new BatteryMetrics(50.0, "CHARGING", null, 50_000L, 0L));
        assertThrows(IllegalArgumentException.class, () -> new BatteryMetrics(50.0, "CHARGING", 80.0, 50_000L, null));
        assertThrows(IllegalArgumentException.class, () -> new BatteryMetrics(50.0, "CHARGING", 95.0, 50_000L, 40_000L));
        assertThrows(IllegalArgumentException.class, () -> new BatteryMetrics(50.0, "CHARGING", -1.0, 50_000L, 40_000L));
        assertThrows(IllegalArgumentException.class, () -> new BatteryMetrics(50.0, "CHARGING", 101.0, 50_000L, 40_000L));
    }
}

package com.fixora.agent.diagnostics;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CpuMetricsTest {

    @Test
    void acceptsValidMetricsAndSupportsExplicitNullsForUnsupportedReadings() {
        CpuMetrics full = new CpuMetrics("  AMD Ryzen 7 5800H  ", 23.4, 8, 16);
        assertEquals("AMD Ryzen 7 5800H", full.processorName());
        assertTrue(full.hasAnyMetric());

        Map<String, Object> map = full.toCharacteristicsMap();
        assertEquals(4, map.size());
        assertFalse(map.containsKey("temperature"));
        assertFalse(map.containsKey("clockSpeed"));

        CpuMetrics empty = new CpuMetrics(null, null, null, null);
        assertFalse(empty.hasAnyMetric());
        assertNull(empty.toCharacteristicsMap().get("processorName"));
    }

    @Test
    void rejectsInvalidValues() {
        assertThrows(IllegalArgumentException.class, () -> new CpuMetrics("   ", 10.0, 4, 8));
        assertThrows(IllegalArgumentException.class, () -> new CpuMetrics("CPU", -1.0, 4, 8));
        assertThrows(IllegalArgumentException.class, () -> new CpuMetrics("CPU", 101.0, 4, 8));
        assertThrows(IllegalArgumentException.class, () -> new CpuMetrics("CPU", Double.NaN, 4, 8));
        assertThrows(IllegalArgumentException.class, () -> new CpuMetrics("CPU", 10.0, 0, 8));
        assertThrows(IllegalArgumentException.class, () -> new CpuMetrics("CPU", 10.0, 4, 0));
    }
}

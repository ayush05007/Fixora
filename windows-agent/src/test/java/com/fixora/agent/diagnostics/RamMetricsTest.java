package com.fixora.agent.diagnostics;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RamMetricsTest {

    @Test
    void acceptsValidMetricsAndExplicitNullsForUnsupportedFields() {
        long total = 16L * 1024 * 1024 * 1024;
        long available = 6L * 1024 * 1024 * 1024;
        long used = total - available;

        RamMetrics valid = new RamMetrics(total, used, available, 62.5);
        assertTrue(valid.hasAnyMetric());

        Map<String, Object> map = valid.toCharacteristicsMap();
        assertEquals(4, map.size());
        assertFalse(map.containsKey("ramSpeed"));
        assertFalse(map.containsKey("speedMHz"));

        RamMetrics empty = new RamMetrics(null, null, null, null);
        assertFalse(empty.hasAnyMetric());
        assertNull(empty.toCharacteristicsMap().get("totalMemoryBytes"));
    }

    @Test
    void rejectsInvalidAndInconsistentMemoryValues() {
        long total = 1000L;

        assertThrows(IllegalArgumentException.class, () -> new RamMetrics(0L, 0L, 0L, 0.0));
        assertThrows(IllegalArgumentException.class, () -> new RamMetrics(-100L, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new RamMetrics(total, -1L, 1001L, 0.0));
        assertThrows(IllegalArgumentException.class, () -> new RamMetrics(total, 1001L, 0L, 100.0));
        assertThrows(IllegalArgumentException.class, () -> new RamMetrics(total, 0L, 1001L, 0.0));
        assertThrows(IllegalArgumentException.class, () -> new RamMetrics(total, 400L, 400L, 40.0));
        assertThrows(IllegalArgumentException.class, () -> new RamMetrics(total, 500L, 500L, -1.0));
        assertThrows(IllegalArgumentException.class, () -> new RamMetrics(total, 500L, 500L, 101.0));
        assertThrows(IllegalArgumentException.class, () -> new RamMetrics(total, 500L, 500L, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new RamMetrics(total, 500L, 500L, 80.0));
    }
}

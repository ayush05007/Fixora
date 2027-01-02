package com.fixora.agent.diagnostics;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WindowsHealthMetricsTest {

    @Test
    void acceptsValidAndPartialUnsupportedWindowsHealthMetrics() {
        WindowsHealthMetrics full = new WindowsHealthMetrics("  11  ", "26100", 3600L, 7, 0, 1, 0, null);
        assertEquals("11", full.windowsVersion());
        assertEquals("26100", full.buildNumber());
        assertTrue(full.hasAnyMetric());

        Map<String, Object> map = full.toCharacteristicsMap();
        assertEquals(8, map.size());
        assertNull(map.get("pendingUpdatesCount"));

        WindowsHealthMetrics empty = new WindowsHealthMetrics(null, null, null, 7, null, null, null, null);
        assertFalse(empty.hasAnyMetric());
    }

    @Test
    void rejectsInvalidWindowsHealthValues() {
        assertThrows(IllegalArgumentException.class, () -> new WindowsHealthMetrics("   ", "26100", 10L, 7, 0, 0, 0, null));
        assertThrows(IllegalArgumentException.class, () -> new WindowsHealthMetrics("11", "bad-build", 10L, 7, 0, 0, 0, null));
        assertThrows(IllegalArgumentException.class, () -> new WindowsHealthMetrics("11", "   ", 10L, 7, 0, 0, 0, null));
        assertThrows(IllegalArgumentException.class, () -> new WindowsHealthMetrics("11", "26100", -1L, 7, 0, 0, 0, null));
        assertThrows(IllegalArgumentException.class, () -> new WindowsHealthMetrics("11", "26100", 10L, 0, 0, 0, 0, null));
        assertThrows(IllegalArgumentException.class, () -> new WindowsHealthMetrics("11", "26100", 10L, 7, -1, 0, 0, null));
        assertThrows(IllegalArgumentException.class, () -> new WindowsHealthMetrics("11", "26100", 10L, 7, 0, -1, 0, null));
        assertThrows(IllegalArgumentException.class, () -> new WindowsHealthMetrics("11", "26100", 10L, 7, 0, 0, -1, null));
        assertThrows(IllegalArgumentException.class, () -> new WindowsHealthMetrics("11", "26100", 10L, 7, 0, 0, 0, -1));
    }
}

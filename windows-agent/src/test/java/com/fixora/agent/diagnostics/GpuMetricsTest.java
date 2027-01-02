package com.fixora.agent.diagnostics;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GpuMetricsTest {

    @Test
    void acceptsValidAndPartialUnsupportedGpuMetrics() {
        GpuMetrics full = new GpuMetrics(
                "  NVIDIA GeForce RTX 3060  ",
                "  NVIDIA  ",
                12.5,
                6_442_450_944L,
                8_589_934_592L
        );
        assertEquals("NVIDIA GeForce RTX 3060", full.gpuName());
        assertEquals("NVIDIA", full.manufacturer());
        assertTrue(full.hasAnyMetric());

        Map<String, Object> map = full.toCharacteristicsMap();
        assertEquals(5, map.size());

        GpuMetrics partial = new GpuMetrics("Intel Iris Xe", "Intel", null, 134_217_728L, null);
        assertTrue(partial.hasAnyMetric());
        assertNull(partial.toCharacteristicsMap().get("gpuUtilizationPercent"));
        assertNull(partial.toCharacteristicsMap().get("sharedMemoryBytes"));

        GpuMetrics empty = new GpuMetrics(null, null, null, null, null);
        assertFalse(empty.hasAnyMetric());
    }

    @Test
    void rejectsInvalidGpuValues() {
        assertThrows(IllegalArgumentException.class, () -> new GpuMetrics("   ", "NVIDIA", null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new GpuMetrics("RTX 3060", "   ", null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new GpuMetrics("RTX 3060", "NVIDIA", -0.1, null, null));
        assertThrows(IllegalArgumentException.class, () -> new GpuMetrics("RTX 3060", "NVIDIA", 100.1, null, null));
        assertThrows(IllegalArgumentException.class, () -> new GpuMetrics("RTX 3060", "NVIDIA", Double.NaN, null, null));
        assertThrows(IllegalArgumentException.class, () -> new GpuMetrics("RTX 3060", "NVIDIA", null, -1L, null));
        assertThrows(IllegalArgumentException.class, () -> new GpuMetrics("RTX 3060", "NVIDIA", null, null, -1L));
    }
}

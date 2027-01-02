package com.fixora.agent.diagnostics;

import org.junit.jupiter.api.Test;
import oshi.hardware.GraphicsCard;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OshiGpuDiagnosticCollectorTest {

    @Test
    void collectsGpuInventoryWithoutFabricatingUnsupportedMetrics() {
        OshiGpuDiagnosticCollector collector = new OshiGpuDiagnosticCollector();
        GpuMetrics metrics = collector.collectGpuMetrics();

        // OSHI does not provide live GPU utilisation or shared GPU memory on Windows
        assertNull(metrics.gpuUtilizationPercent());
        assertNull(metrics.sharedMemoryBytes());

        if (metrics.hasAnyMetric()) {
            if (metrics.gpuName() != null) {
                assertFalse(metrics.gpuName().isBlank());
            }
            if (metrics.dedicatedMemoryBytes() != null) {
                assertTrue(metrics.dedicatedMemoryBytes() >= 0);
            }
        }
    }

    @Test
    void handlesEmptyGraphicsCardListExplicitly() {
        OshiGpuDiagnosticCollector collector = new OshiGpuDiagnosticCollector(List.<GraphicsCard>of());
        GpuMetrics metrics = collector.collectGpuMetrics();

        assertFalse(metrics.hasAnyMetric());
        assertEquals(new GpuMetrics(null, null, null, null, null), metrics);
    }
}

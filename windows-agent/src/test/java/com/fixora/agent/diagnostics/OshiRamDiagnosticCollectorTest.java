package com.fixora.agent.diagnostics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OshiRamDiagnosticCollectorTest {

    @Test
    void collectsFourRamMetricsOnCurrentMachineUsingOshi() {
        OshiRamDiagnosticCollector collector = new OshiRamDiagnosticCollector();

        RamMetrics metrics = collector.collectRamMetrics();

        assertNotNull(metrics.totalMemoryBytes());
        assertTrue(metrics.totalMemoryBytes() > 0);
        assertNotNull(metrics.availableMemoryBytes());
        assertNotNull(metrics.usedMemoryBytes());
        assertEquals(metrics.totalMemoryBytes(), metrics.usedMemoryBytes() + metrics.availableMemoryBytes());
        assertNotNull(metrics.memoryUsagePercent());
        assertTrue(metrics.memoryUsagePercent() >= 0.0 && metrics.memoryUsagePercent() <= 100.0);
    }
}

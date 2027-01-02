package com.fixora.agent.diagnostics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OshiCpuDiagnosticCollectorTest {

    @Test
    void collectsFourCpuMetricsOnCurrentMachineUsingOshi() {
        OshiCpuDiagnosticCollector collector = new OshiCpuDiagnosticCollector();

        CpuMetrics metrics = collector.collectCpuMetrics();

        assertNotNull(metrics.processorName());
        assertTrue(metrics.physicalCores() != null && metrics.physicalCores() > 0);
        assertTrue(metrics.logicalProcessors() != null && metrics.logicalProcessors() >= metrics.physicalCores());
        if (metrics.cpuUtilizationPercent() != null) {
            assertTrue(metrics.cpuUtilizationPercent() >= 0.0 && metrics.cpuUtilizationPercent() <= 100.0);
        }
    }
}

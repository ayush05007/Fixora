package com.fixora.agent.diagnostics;

@FunctionalInterface
public interface GpuDiagnosticCollector {

    GpuMetrics collectGpuMetrics();
}

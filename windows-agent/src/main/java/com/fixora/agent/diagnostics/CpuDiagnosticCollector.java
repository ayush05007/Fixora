package com.fixora.agent.diagnostics;

@FunctionalInterface
public interface CpuDiagnosticCollector {

    CpuMetrics collectCpuMetrics();
}

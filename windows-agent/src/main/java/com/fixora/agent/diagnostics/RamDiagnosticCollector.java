package com.fixora.agent.diagnostics;

@FunctionalInterface
public interface RamDiagnosticCollector {

    RamMetrics collectRamMetrics();
}

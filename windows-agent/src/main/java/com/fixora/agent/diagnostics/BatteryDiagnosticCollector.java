package com.fixora.agent.diagnostics;

@FunctionalInterface
public interface BatteryDiagnosticCollector {

    BatteryMetrics collectBatteryMetrics();
}

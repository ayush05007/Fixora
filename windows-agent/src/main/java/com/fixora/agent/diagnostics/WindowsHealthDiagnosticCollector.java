package com.fixora.agent.diagnostics;

@FunctionalInterface
public interface WindowsHealthDiagnosticCollector {

    WindowsHealthMetrics collectWindowsHealthMetrics();
}

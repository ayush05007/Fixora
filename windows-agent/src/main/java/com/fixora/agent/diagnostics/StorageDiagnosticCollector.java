package com.fixora.agent.diagnostics;

@FunctionalInterface
public interface StorageDiagnosticCollector {

    StorageMetrics collectStorageMetrics();
}

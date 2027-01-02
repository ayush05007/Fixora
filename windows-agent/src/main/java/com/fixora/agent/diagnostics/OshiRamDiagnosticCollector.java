package com.fixora.agent.diagnostics;

import oshi.SystemInfo;
import oshi.hardware.GlobalMemory;

/**
 * Collects the four agreed RAM metrics using OSHI.
 */
public class OshiRamDiagnosticCollector implements RamDiagnosticCollector {

    private final GlobalMemory memory;

    public OshiRamDiagnosticCollector() {
        this(new SystemInfo().getHardware().getMemory());
    }

    OshiRamDiagnosticCollector(GlobalMemory memory) {
        this.memory = memory;
    }

    @Override
    public RamMetrics collectRamMetrics() {
        long rawTotal = memory.getTotal();
        Long totalBytes = (rawTotal > 0) ? rawTotal : null;

        long rawAvailable = memory.getAvailable();
        Long availableBytes = (rawAvailable >= 0 && (totalBytes == null || rawAvailable <= totalBytes))
                ? rawAvailable
                : null;

        Long usedBytes = (totalBytes != null && availableBytes != null)
                ? (totalBytes - availableBytes)
                : null;

        Double usagePercent = null;
        if (totalBytes != null && usedBytes != null) {
            double calculated = Math.round(((usedBytes * 100.0) / totalBytes) * 10.0) / 10.0;
            usagePercent = Math.min(100.0, Math.max(0.0, calculated));
        }

        return new RamMetrics(totalBytes, usedBytes, availableBytes, usagePercent);
    }
}

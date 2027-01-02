package com.fixora.agent.diagnostics;

import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;

/**
 * Collects the four agreed CPU metrics using OSHI without multi-second sampling delays.
 */
public class OshiCpuDiagnosticCollector implements CpuDiagnosticCollector {

    private static final long MIN_TICK_ELAPSED_MS = 50L;
    private static final long SHORT_SAMPLE_DELAY_MS = 200L;

    private final CentralProcessor processor;
    private long[] previousTicks;
    private long previousTicksTimestampMs;

    public OshiCpuDiagnosticCollector() {
        this(new SystemInfo().getHardware().getProcessor());
    }

    OshiCpuDiagnosticCollector(CentralProcessor processor) {
        this.processor = processor;
        this.previousTicks = processor.getSystemCpuLoadTicks();
        this.previousTicksTimestampMs = System.currentTimeMillis();
    }

    @Override
    public CpuMetrics collectCpuMetrics() {
        String rawName = (processor.getProcessorIdentifier() != null)
                ? processor.getProcessorIdentifier().getName()
                : null;
        String processorName = (rawName != null && !rawName.isBlank()) ? rawName.trim() : null;

        int rawPhysical = processor.getPhysicalProcessorCount();
        Integer physicalCores = (rawPhysical > 0) ? rawPhysical : null;

        int rawLogical = processor.getLogicalProcessorCount();
        Integer logicalProcessors = (rawLogical > 0) ? rawLogical : null;

        Double cpuUtilizationPercent = readInstantUtilizationPercent();

        return new CpuMetrics(processorName, cpuUtilizationPercent, physicalCores, logicalProcessors);
    }

    private synchronized Double readInstantUtilizationPercent() {
        long nowMs = System.currentTimeMillis();
        double load;
        if (previousTicks != null && (nowMs - previousTicksTimestampMs) >= MIN_TICK_ELAPSED_MS) {
            load = processor.getSystemCpuLoadBetweenTicks(previousTicks);
            previousTicks = processor.getSystemCpuLoadTicks();
            previousTicksTimestampMs = nowMs;
        } else {
            load = processor.getSystemCpuLoad(SHORT_SAMPLE_DELAY_MS);
            previousTicks = processor.getSystemCpuLoadTicks();
            previousTicksTimestampMs = System.currentTimeMillis();
        }

        if (Double.isNaN(load) || Double.isInfinite(load) || load < 0.0) {
            return null;
        }
        double percent = Math.round(load * 1000.0) / 10.0;
        return Math.min(100.0, Math.max(0.0, percent));
    }
}

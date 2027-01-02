package com.fixora.agent.diagnostics;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Immutable holder for the four agreed Fixora CPU metrics.
 * Null values explicitly represent unsupported or unavailable readings.
 */
public record CpuMetrics(
        String processorName,
        Double cpuUtilizationPercent,
        Integer physicalCores,
        Integer logicalProcessors
) {
    public CpuMetrics {
        if (processorName != null) {
            processorName = processorName.trim();
            if (processorName.isEmpty()) {
                throw new IllegalArgumentException("processorName must not be blank");
            }
        }
        if (cpuUtilizationPercent != null) {
            if (Double.isNaN(cpuUtilizationPercent) || Double.isInfinite(cpuUtilizationPercent)
                    || cpuUtilizationPercent < 0.0 || cpuUtilizationPercent > 100.0) {
                throw new IllegalArgumentException("cpuUtilizationPercent must be between 0 and 100");
            }
        }
        if (physicalCores != null && physicalCores <= 0) {
            throw new IllegalArgumentException("physicalCores must be positive");
        }
        if (logicalProcessors != null && logicalProcessors <= 0) {
            throw new IllegalArgumentException("logicalProcessors must be positive");
        }
    }

    public boolean hasAnyMetric() {
        return processorName != null
                || cpuUtilizationPercent != null
                || physicalCores != null
                || logicalProcessors != null;
    }

    public Map<String, Object> toCharacteristicsMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("processorName", processorName);
        map.put("cpuUtilizationPercent", cpuUtilizationPercent);
        map.put("physicalCores", physicalCores);
        map.put("logicalProcessors", logicalProcessors);
        return Collections.unmodifiableMap(map);
    }
}

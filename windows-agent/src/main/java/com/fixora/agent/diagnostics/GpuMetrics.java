package com.fixora.agent.diagnostics;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Immutable holder for the agreed Fixora GPU metrics.
 * Null values explicitly represent unsupported or unavailable readings.
 */
public record GpuMetrics(
        String gpuName,
        String manufacturer,
        Double gpuUtilizationPercent,
        Long dedicatedMemoryBytes,
        Long sharedMemoryBytes
) {
    public GpuMetrics {
        if (gpuName != null) {
            gpuName = gpuName.trim();
            if (gpuName.isEmpty()) {
                throw new IllegalArgumentException("gpuName must not be blank");
            }
        }
        if (manufacturer != null) {
            manufacturer = manufacturer.trim();
            if (manufacturer.isEmpty()) {
                throw new IllegalArgumentException("manufacturer must not be blank");
            }
        }
        if (gpuUtilizationPercent != null) {
            if (Double.isNaN(gpuUtilizationPercent) || Double.isInfinite(gpuUtilizationPercent)
                    || gpuUtilizationPercent < 0.0 || gpuUtilizationPercent > 100.0) {
                throw new IllegalArgumentException("gpuUtilizationPercent must be between 0 and 100");
            }
        }
        if (dedicatedMemoryBytes != null && dedicatedMemoryBytes < 0) {
            throw new IllegalArgumentException("dedicatedMemoryBytes must not be negative");
        }
        if (sharedMemoryBytes != null && sharedMemoryBytes < 0) {
            throw new IllegalArgumentException("sharedMemoryBytes must not be negative");
        }
    }

    public boolean hasAnyMetric() {
        return gpuName != null
                || manufacturer != null
                || gpuUtilizationPercent != null
                || dedicatedMemoryBytes != null
                || sharedMemoryBytes != null;
    }

    public Map<String, Object> toCharacteristicsMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("gpuName", gpuName);
        map.put("manufacturer", manufacturer);
        map.put("gpuUtilizationPercent", gpuUtilizationPercent);
        map.put("dedicatedMemoryBytes", dedicatedMemoryBytes);
        map.put("sharedMemoryBytes", sharedMemoryBytes);
        return Collections.unmodifiableMap(map);
    }
}

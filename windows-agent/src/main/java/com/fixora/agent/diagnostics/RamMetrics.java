package com.fixora.agent.diagnostics;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Immutable holder for the four agreed Fixora RAM metrics (memory in bytes).
 * Null values explicitly represent unsupported or unavailable readings.
 */
public record RamMetrics(
        Long totalMemoryBytes,
        Long usedMemoryBytes,
        Long availableMemoryBytes,
        Double memoryUsagePercent
) {
    private static final double USAGE_ROUNDING_TOLERANCE = 0.5;

    public RamMetrics {
        if (totalMemoryBytes != null && totalMemoryBytes <= 0) {
            throw new IllegalArgumentException("totalMemoryBytes must be positive");
        }
        if (usedMemoryBytes != null && usedMemoryBytes < 0) {
            throw new IllegalArgumentException("usedMemoryBytes must not be negative");
        }
        if (availableMemoryBytes != null && availableMemoryBytes < 0) {
            throw new IllegalArgumentException("availableMemoryBytes must not be negative");
        }
        if (totalMemoryBytes != null && usedMemoryBytes != null && usedMemoryBytes > totalMemoryBytes) {
            throw new IllegalArgumentException("usedMemoryBytes must not exceed totalMemoryBytes");
        }
        if (totalMemoryBytes != null && availableMemoryBytes != null && availableMemoryBytes > totalMemoryBytes) {
            throw new IllegalArgumentException("availableMemoryBytes must not exceed totalMemoryBytes");
        }
        if (totalMemoryBytes != null && usedMemoryBytes != null && availableMemoryBytes != null
                && usedMemoryBytes + availableMemoryBytes != totalMemoryBytes) {
            throw new IllegalArgumentException("usedMemoryBytes + availableMemoryBytes must equal totalMemoryBytes");
        }
        if (memoryUsagePercent != null) {
            if (Double.isNaN(memoryUsagePercent) || Double.isInfinite(memoryUsagePercent)
                    || memoryUsagePercent < 0.0 || memoryUsagePercent > 100.0) {
                throw new IllegalArgumentException("memoryUsagePercent must be between 0 and 100");
            }
            if (totalMemoryBytes != null && usedMemoryBytes != null) {
                double expected = (usedMemoryBytes * 100.0) / totalMemoryBytes;
                if (Math.abs(memoryUsagePercent - expected) > USAGE_ROUNDING_TOLERANCE) {
                    throw new IllegalArgumentException("memoryUsagePercent is inconsistent with memory values");
                }
            }
        }
    }

    public boolean hasAnyMetric() {
        return totalMemoryBytes != null
                || usedMemoryBytes != null
                || availableMemoryBytes != null
                || memoryUsagePercent != null;
    }

    public Map<String, Object> toCharacteristicsMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("totalMemoryBytes", totalMemoryBytes);
        map.put("usedMemoryBytes", usedMemoryBytes);
        map.put("availableMemoryBytes", availableMemoryBytes);
        map.put("memoryUsagePercent", memoryUsagePercent);
        return Collections.unmodifiableMap(map);
    }
}

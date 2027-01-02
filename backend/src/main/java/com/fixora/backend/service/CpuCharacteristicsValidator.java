package com.fixora.backend.service;

import java.util.Map;

/**
 * Validates incoming CPU diagnostic characteristics against Fixora's agreed rules.
 * Null values are permitted to explicitly represent unsupported metrics on a device.
 */
public final class CpuCharacteristicsValidator {

    private CpuCharacteristicsValidator() {
    }

    public static void validate(Map<String, Object> characteristics) {
        if (characteristics == null) {
            return;
        }

        if (characteristics.containsKey("processorName")) {
            Object raw = characteristics.get("processorName");
            if (raw != null) {
                if (!(raw instanceof String name) || name.isBlank()) {
                    throw new InvalidAgentMessageException("CPU processorName must be a non-blank string");
                }
            }
        }

        if (characteristics.containsKey("cpuUtilizationPercent")) {
            Object raw = characteristics.get("cpuUtilizationPercent");
            if (raw != null) {
                if (!(raw instanceof Number num)) {
                    throw new InvalidAgentMessageException("CPU cpuUtilizationPercent must be a number");
                }
                double value = num.doubleValue();
                if (Double.isNaN(value) || Double.isInfinite(value) || value < 0.0 || value > 100.0) {
                    throw new InvalidAgentMessageException("CPU cpuUtilizationPercent must be between 0 and 100");
                }
            }
        }

        validatePositiveInteger(characteristics, "physicalCores");
        validatePositiveInteger(characteristics, "logicalProcessors");
    }

    private static void validatePositiveInteger(Map<String, Object> characteristics, String key) {
        if (!characteristics.containsKey(key)) {
            return;
        }
        Object raw = characteristics.get(key);
        if (raw == null) {
            return;
        }
        if (!(raw instanceof Integer || raw instanceof Long)) {
            throw new InvalidAgentMessageException("CPU " + key + " must be an integer");
        }
        long value = ((Number) raw).longValue();
        if (value <= 0) {
            throw new InvalidAgentMessageException("CPU " + key + " must be positive");
        }
    }
}

package com.fixora.backend.service;

import java.util.Map;

/**
 * Validates incoming GPU diagnostic characteristics against Fixora's agreed rules.
 * Null values are permitted to explicitly represent unsupported metrics on a device.
 */
public final class GpuCharacteristicsValidator {

    private GpuCharacteristicsValidator() {
    }

    public static void validate(Map<String, Object> characteristics) {
        if (characteristics == null) {
            return;
        }

        validateNonBlankStringIfPresent(characteristics, "gpuName");
        validateNonBlankStringIfPresent(characteristics, "manufacturer");
        validateUtilizationIfPresent(characteristics);
        validateNonNegativeIntegerIfPresent(characteristics, "dedicatedMemoryBytes");
        validateNonNegativeIntegerIfPresent(characteristics, "sharedMemoryBytes");
    }

    private static void validateNonBlankStringIfPresent(Map<String, Object> characteristics, String key) {
        if (!characteristics.containsKey(key)) {
            return;
        }
        Object raw = characteristics.get(key);
        if (raw != null) {
            if (!(raw instanceof String value) || value.isBlank()) {
                throw new InvalidAgentMessageException("GPU " + key + " must be a non-blank string");
            }
        }
    }

    private static void validateUtilizationIfPresent(Map<String, Object> characteristics) {
        if (!characteristics.containsKey("gpuUtilizationPercent")) {
            return;
        }
        Object raw = characteristics.get("gpuUtilizationPercent");
        if (raw == null) {
            return;
        }
        if (!(raw instanceof Number num)) {
            throw new InvalidAgentMessageException("GPU gpuUtilizationPercent must be a number");
        }
        double value = num.doubleValue();
        if (Double.isNaN(value) || Double.isInfinite(value) || value < 0.0 || value > 100.0) {
            throw new InvalidAgentMessageException("GPU gpuUtilizationPercent must be between 0 and 100");
        }
    }

    private static void validateNonNegativeIntegerIfPresent(Map<String, Object> characteristics, String key) {
        if (!characteristics.containsKey(key)) {
            return;
        }
        Object raw = characteristics.get(key);
        if (raw == null) {
            return;
        }
        if (!(raw instanceof Integer || raw instanceof Long)) {
            throw new InvalidAgentMessageException("GPU " + key + " must be an integer");
        }
        long value = ((Number) raw).longValue();
        if (value < 0) {
            throw new InvalidAgentMessageException("GPU " + key + " must not be negative");
        }
    }
}

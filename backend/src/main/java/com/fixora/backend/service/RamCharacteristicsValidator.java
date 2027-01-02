package com.fixora.backend.service;

import java.util.Map;

/**
 * Validates incoming RAM diagnostic characteristics against Fixora's agreed rules.
 * Null values are permitted to explicitly represent unsupported metrics on a device.
 */
public final class RamCharacteristicsValidator {

    private static final double USAGE_ROUNDING_TOLERANCE = 0.5;

    private RamCharacteristicsValidator() {
    }

    public static void validate(Map<String, Object> characteristics) {
        if (characteristics == null) {
            return;
        }

        Long totalBytes = parseNonNegativeOrPositiveInteger(characteristics, "totalMemoryBytes", true);
        Long usedBytes = parseNonNegativeOrPositiveInteger(characteristics, "usedMemoryBytes", false);
        Long availableBytes = parseNonNegativeOrPositiveInteger(characteristics, "availableMemoryBytes", false);
        Double usagePercent = parseUsagePercent(characteristics);

        if (totalBytes != null && usedBytes != null && usedBytes > totalBytes) {
            throw new InvalidAgentMessageException("RAM usedMemoryBytes must not exceed totalMemoryBytes");
        }
        if (totalBytes != null && availableBytes != null && availableBytes > totalBytes) {
            throw new InvalidAgentMessageException("RAM availableMemoryBytes must not exceed totalMemoryBytes");
        }
        if (totalBytes != null && usedBytes != null && availableBytes != null
                && usedBytes + availableBytes != totalBytes) {
            throw new InvalidAgentMessageException("RAM usedMemoryBytes + availableMemoryBytes must equal totalMemoryBytes");
        }
        if (usagePercent != null && totalBytes != null && usedBytes != null) {
            double expected = (usedBytes * 100.0) / totalBytes;
            if (Math.abs(usagePercent - expected) > USAGE_ROUNDING_TOLERANCE) {
                throw new InvalidAgentMessageException("RAM memoryUsagePercent is inconsistent with memory values");
            }
        }
    }

    private static Long parseNonNegativeOrPositiveInteger(
            Map<String, Object> characteristics,
            String key,
            boolean mustBePositive
    ) {
        if (!characteristics.containsKey(key)) {
            return null;
        }
        Object raw = characteristics.get(key);
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Integer || raw instanceof Long)) {
            throw new InvalidAgentMessageException("RAM " + key + " must be an integer");
        }
        long value = ((Number) raw).longValue();
        if (mustBePositive && value <= 0) {
            throw new InvalidAgentMessageException("RAM " + key + " must be positive");
        }
        if (!mustBePositive && value < 0) {
            throw new InvalidAgentMessageException("RAM " + key + " must not be negative");
        }
        return value;
    }

    private static Double parseUsagePercent(Map<String, Object> characteristics) {
        if (!characteristics.containsKey("memoryUsagePercent")) {
            return null;
        }
        Object raw = characteristics.get("memoryUsagePercent");
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Number num)) {
            throw new InvalidAgentMessageException("RAM memoryUsagePercent must be a number");
        }
        double value = num.doubleValue();
        if (Double.isNaN(value) || Double.isInfinite(value) || value < 0.0 || value > 100.0) {
            throw new InvalidAgentMessageException("RAM memoryUsagePercent must be between 0 and 100");
        }
        return value;
    }
}

package com.fixora.backend.service;

import java.util.List;
import java.util.Map;

/**
 * Validates incoming Storage diagnostic characteristics against Fixora's agreed rules.
 * Null values are permitted to explicitly represent unsupported drive fields.
 */
public final class StorageCharacteristicsValidator {

    private static final double USAGE_TOLERANCE_PERCENT = 1.0;

    private StorageCharacteristicsValidator() {
    }

    public static void validate(Map<String, Object> characteristics) {
        if (characteristics == null) {
            return;
        }
        if (!characteristics.containsKey("drives")) {
            return;
        }
        Object rawDrives = characteristics.get("drives");
        if (!(rawDrives instanceof List<?> drives) || drives.isEmpty()) {
            throw new InvalidAgentMessageException("Storage drives must be a non-empty list");
        }

        for (Object item : drives) {
            if (!(item instanceof Map<?, ?> drive)) {
                throw new InvalidAgentMessageException("Each storage drive entry must be an object");
            }
            validateDrive(drive);
        }
    }

    private static void validateDrive(Map<?, ?> drive) {
        Object rawName = drive.get("driveName");
        if (!(rawName instanceof String name) || name.isBlank()) {
            throw new InvalidAgentMessageException("Storage driveName must be a non-blank string");
        }

        validateOptionalNonBlankString(drive, "driveType");
        validateOptionalNonBlankString(drive, "healthStatus");

        Long totalBytes = parseInteger(drive, "totalStorageBytes", true);
        Long usedBytes = parseInteger(drive, "usedStorageBytes", false);
        Long availableBytes = parseInteger(drive, "availableStorageBytes", false);
        Double usedPercentage = parseUsagePercentage(drive);

        if (totalBytes != null && usedBytes != null && usedBytes > totalBytes) {
            throw new InvalidAgentMessageException("Storage usedStorageBytes must not exceed totalStorageBytes");
        }
        if (totalBytes != null && availableBytes != null && availableBytes > totalBytes) {
            throw new InvalidAgentMessageException("Storage availableStorageBytes must not exceed totalStorageBytes");
        }
        if (totalBytes != null && usedBytes != null && availableBytes != null) {
            long sum = usedBytes + availableBytes;
            if (sum > totalBytes) {
                throw new InvalidAgentMessageException("Storage usedStorageBytes + availableStorageBytes must not exceed totalStorageBytes");
            }
            long maxReservedTolerance = Math.max(1024L, totalBytes / 10L);
            if ((totalBytes - sum) > maxReservedTolerance) {
                throw new InvalidAgentMessageException("Storage capacity values are inconsistent");
            }
        }
        if (usedPercentage != null && totalBytes != null && usedBytes != null) {
            double expected = (usedBytes * 100.0) / totalBytes;
            if (Math.abs(usedPercentage - expected) > USAGE_TOLERANCE_PERCENT) {
                throw new InvalidAgentMessageException("Storage usedPercentage is inconsistent with used and total storage");
            }
        }
    }

    private static void validateOptionalNonBlankString(Map<?, ?> drive, String key) {
        if (!drive.containsKey(key)) {
            return;
        }
        Object raw = drive.get(key);
        if (raw != null && (!(raw instanceof String str) || str.isBlank())) {
            throw new InvalidAgentMessageException("Storage " + key + " must be a non-blank string");
        }
    }

    private static Long parseInteger(Map<?, ?> drive, String key, boolean mustBePositive) {
        if (!drive.containsKey(key)) {
            return null;
        }
        Object raw = drive.get(key);
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Integer || raw instanceof Long)) {
            throw new InvalidAgentMessageException("Storage " + key + " must be an integer");
        }
        long value = ((Number) raw).longValue();
        if (mustBePositive && value <= 0) {
            throw new InvalidAgentMessageException("Storage " + key + " must be positive");
        }
        if (!mustBePositive && value < 0) {
            throw new InvalidAgentMessageException("Storage " + key + " must not be negative");
        }
        return value;
    }

    private static Double parseUsagePercentage(Map<?, ?> drive) {
        if (!drive.containsKey("usedPercentage")) {
            return null;
        }
        Object raw = drive.get("usedPercentage");
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Number num)) {
            throw new InvalidAgentMessageException("Storage usedPercentage must be a number");
        }
        double value = num.doubleValue();
        if (Double.isNaN(value) || Double.isInfinite(value) || value < 0.0 || value > 100.0) {
            throw new InvalidAgentMessageException("Storage usedPercentage must be between 0 and 100");
        }
        return value;
    }
}

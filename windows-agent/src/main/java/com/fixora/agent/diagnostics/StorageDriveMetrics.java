package com.fixora.agent.diagnostics;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Immutable metrics for a single detected storage drive.
 * Null values explicitly represent unsupported or unavailable information.
 */
public record StorageDriveMetrics(
        String driveName,
        String driveType,
        Long totalStorageBytes,
        Long usedStorageBytes,
        Double usedPercentage,
        Long availableStorageBytes,
        String healthStatus
) {
    private static final double USAGE_TOLERANCE_PERCENT = 1.0;

    public StorageDriveMetrics {
        if (driveName == null || driveName.isBlank()) {
            throw new IllegalArgumentException("driveName must not be blank");
        }
        driveName = driveName.trim();

        if (driveType != null) {
            driveType = driveType.trim();
            if (driveType.isEmpty()) {
                throw new IllegalArgumentException("driveType must not be blank when provided");
            }
        }
        if (totalStorageBytes != null && totalStorageBytes <= 0) {
            throw new IllegalArgumentException("totalStorageBytes must be positive");
        }
        if (usedStorageBytes != null && usedStorageBytes < 0) {
            throw new IllegalArgumentException("usedStorageBytes must not be negative");
        }
        if (availableStorageBytes != null && availableStorageBytes < 0) {
            throw new IllegalArgumentException("availableStorageBytes must not be negative");
        }
        if (totalStorageBytes != null && usedStorageBytes != null && usedStorageBytes > totalStorageBytes) {
            throw new IllegalArgumentException("usedStorageBytes must not exceed totalStorageBytes");
        }
        if (totalStorageBytes != null && availableStorageBytes != null && availableStorageBytes > totalStorageBytes) {
            throw new IllegalArgumentException("availableStorageBytes must not exceed totalStorageBytes");
        }
        if (totalStorageBytes != null && usedStorageBytes != null && availableStorageBytes != null) {
            long sum = usedStorageBytes + availableStorageBytes;
            if (sum > totalStorageBytes) {
                throw new IllegalArgumentException("usedStorageBytes + availableStorageBytes must not exceed totalStorageBytes");
            }
            // Allow up to 10% difference for filesystem-reserved blocks, but reject grossly inconsistent totals.
            long maxReservedTolerance = Math.max(1024L, totalStorageBytes / 10L);
            if ((totalStorageBytes - sum) > maxReservedTolerance) {
                throw new IllegalArgumentException("usedStorageBytes + availableStorageBytes is inconsistent with totalStorageBytes");
            }
        }
        if (usedPercentage != null) {
            if (Double.isNaN(usedPercentage) || Double.isInfinite(usedPercentage)
                    || usedPercentage < 0.0 || usedPercentage > 100.0) {
                throw new IllegalArgumentException("usedPercentage must be between 0 and 100");
            }
            if (totalStorageBytes != null && usedStorageBytes != null) {
                double expected = (usedStorageBytes * 100.0) / totalStorageBytes;
                if (Math.abs(usedPercentage - expected) > USAGE_TOLERANCE_PERCENT) {
                    throw new IllegalArgumentException("usedPercentage is inconsistent with used and total storage");
                }
            }
        }
        if (healthStatus != null) {
            healthStatus = healthStatus.trim();
            if (healthStatus.isEmpty()) {
                throw new IllegalArgumentException("healthStatus must not be blank when provided");
            }
        }
    }

    public Map<String, Object> toCharacteristicsMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("driveName", driveName);
        map.put("driveType", driveType);
        map.put("totalStorageBytes", totalStorageBytes);
        map.put("usedStorageBytes", usedStorageBytes);
        map.put("usedPercentage", usedPercentage);
        map.put("availableStorageBytes", availableStorageBytes);
        map.put("healthStatus", healthStatus);
        return Collections.unmodifiableMap(map);
    }
}

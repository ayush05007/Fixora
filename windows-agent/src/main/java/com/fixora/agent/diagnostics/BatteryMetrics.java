package com.fixora.agent.diagnostics;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Immutable holder for the five agreed Fixora Battery metrics.
 * Null values explicitly represent unsupported or unavailable readings.
 */
public record BatteryMetrics(
        Double batteryPercentage,
        String chargingStatus,
        Double batteryHealthPercent,
        Long designCapacity,
        Long fullChargeCapacity
) {
    public static final Set<String> SUPPORTED_CHARGING_STATUSES = Set.of(
            "CHARGING",
            "DISCHARGING",
            "NOT_CHARGING"
    );

    private static final double HEALTH_ROUNDING_TOLERANCE = 0.5;

    public BatteryMetrics {
        if (batteryPercentage != null) {
            if (Double.isNaN(batteryPercentage) || Double.isInfinite(batteryPercentage)
                    || batteryPercentage < 0.0 || batteryPercentage > 100.0) {
                throw new IllegalArgumentException("batteryPercentage must be between 0 and 100");
            }
        }
        if (chargingStatus != null) {
            chargingStatus = chargingStatus.trim();
            if (!SUPPORTED_CHARGING_STATUSES.contains(chargingStatus)) {
                throw new IllegalArgumentException("Unsupported chargingStatus: " + chargingStatus);
            }
        }
        if (designCapacity != null && designCapacity <= 0) {
            throw new IllegalArgumentException("designCapacity must be positive");
        }
        if (fullChargeCapacity != null && fullChargeCapacity <= 0) {
            throw new IllegalArgumentException("fullChargeCapacity must be positive");
        }
        if (batteryHealthPercent != null) {
            if (Double.isNaN(batteryHealthPercent) || Double.isInfinite(batteryHealthPercent)
                    || batteryHealthPercent < 0.0 || batteryHealthPercent > 100.0) {
                throw new IllegalArgumentException("batteryHealthPercent must be between 0 and 100");
            }
            if (designCapacity == null || fullChargeCapacity == null) {
                throw new IllegalArgumentException(
                        "batteryHealthPercent requires both designCapacity and fullChargeCapacity"
                );
            }
            double expected = Math.min(100.0, (fullChargeCapacity * 100.0) / designCapacity);
            if (Math.abs(batteryHealthPercent - expected) > HEALTH_ROUNDING_TOLERANCE) {
                throw new IllegalArgumentException("batteryHealthPercent is inconsistent with capacity values");
            }
        }
    }

    public boolean hasAnyMetric() {
        return batteryPercentage != null
                || chargingStatus != null
                || batteryHealthPercent != null
                || designCapacity != null
                || fullChargeCapacity != null;
    }

    public Map<String, Object> toCharacteristicsMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("batteryPercentage", batteryPercentage);
        map.put("chargingStatus", chargingStatus);
        map.put("batteryHealthPercent", batteryHealthPercent);
        map.put("designCapacity", designCapacity);
        map.put("fullChargeCapacity", fullChargeCapacity);
        return Collections.unmodifiableMap(map);
    }
}

package com.fixora.backend.service;

import java.util.Map;
import java.util.Set;

/**
 * Validates incoming Battery diagnostic characteristics against Fixora's agreed rules.
 * Null values are permitted to explicitly represent unsupported metrics on a device.
 */
public final class BatteryCharacteristicsValidator {

    public static final Set<String> SUPPORTED_CHARGING_STATUSES = Set.of(
            "CHARGING",
            "DISCHARGING",
            "NOT_CHARGING"
    );

    private static final double HEALTH_ROUNDING_TOLERANCE = 0.5;

    private BatteryCharacteristicsValidator() {
    }

    public static void validate(Map<String, Object> characteristics) {
        if (characteristics == null) {
            return;
        }

        parsePercentIfPresent(characteristics, "batteryPercentage");
        validateChargingStatusIfPresent(characteristics);

        Long designCapacity = parsePositiveIntegerIfPresent(characteristics, "designCapacity");
        Long fullChargeCapacity = parsePositiveIntegerIfPresent(characteristics, "fullChargeCapacity");
        Double healthPercent = parsePercentIfPresent(characteristics, "batteryHealthPercent");

        if (healthPercent != null) {
            if (designCapacity == null || fullChargeCapacity == null) {
                throw new InvalidAgentMessageException(
                        "Battery batteryHealthPercent requires both designCapacity and fullChargeCapacity"
                );
            }
            double expected = Math.min(100.0, (fullChargeCapacity * 100.0) / designCapacity);
            if (Math.abs(healthPercent - expected) > HEALTH_ROUNDING_TOLERANCE) {
                throw new InvalidAgentMessageException(
                        "Battery batteryHealthPercent is inconsistent with capacity values"
                );
            }
        }
    }

    private static Double parsePercentIfPresent(Map<String, Object> characteristics, String key) {
        if (!characteristics.containsKey(key)) {
            return null;
        }
        Object raw = characteristics.get(key);
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Number num)) {
            throw new InvalidAgentMessageException("Battery " + key + " must be a number");
        }
        double value = num.doubleValue();
        if (Double.isNaN(value) || Double.isInfinite(value) || value < 0.0 || value > 100.0) {
            throw new InvalidAgentMessageException("Battery " + key + " must be between 0 and 100");
        }
        return value;
    }

    private static void validateChargingStatusIfPresent(Map<String, Object> characteristics) {
        if (!characteristics.containsKey("chargingStatus")) {
            return;
        }
        Object raw = characteristics.get("chargingStatus");
        if (raw == null) {
            return;
        }
        if (!(raw instanceof String status) || !SUPPORTED_CHARGING_STATUSES.contains(status)) {
            throw new InvalidAgentMessageException("Battery chargingStatus is invalid");
        }
    }

    private static Long parsePositiveIntegerIfPresent(Map<String, Object> characteristics, String key) {
        if (!characteristics.containsKey(key)) {
            return null;
        }
        Object raw = characteristics.get(key);
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Integer || raw instanceof Long)) {
            throw new InvalidAgentMessageException("Battery " + key + " must be an integer");
        }
        long value = ((Number) raw).longValue();
        if (value <= 0) {
            throw new InvalidAgentMessageException("Battery " + key + " must be positive");
        }
        return value;
    }
}

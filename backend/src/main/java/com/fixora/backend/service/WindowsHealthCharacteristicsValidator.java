package com.fixora.backend.service;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * Validates incoming Windows Health diagnostic characteristics against Fixora's agreed rules.
 * Null values are permitted to explicitly represent unsupported metrics on a device.
 */
public final class WindowsHealthCharacteristicsValidator {

    private static final Pattern BUILD_NUMBER_PATTERN = Pattern.compile("^[0-9]+(\\.[0-9]+)*$");

    private WindowsHealthCharacteristicsValidator() {
    }

    public static void validate(Map<String, Object> characteristics) {
        if (characteristics == null) {
            return;
        }

        if (characteristics.containsKey("windowsVersion")) {
            Object raw = characteristics.get("windowsVersion");
            if (raw != null && (!(raw instanceof String version) || version.isBlank())) {
                throw new InvalidAgentMessageException("Windows Health windowsVersion must be a non-blank string");
            }
        }

        if (characteristics.containsKey("buildNumber")) {
            Object raw = characteristics.get("buildNumber");
            if (raw != null) {
                if (!(raw instanceof String build)
                        || build.isBlank()
                        || !BUILD_NUMBER_PATTERN.matcher(build.trim()).matches()) {
                    throw new InvalidAgentMessageException("Windows Health buildNumber must be a valid numeric build string");
                }
            }
        }

        validateNonNegativeIntegerIfPresent(characteristics, "systemUptimeSeconds");
        validatePositiveIntegerIfPresent(characteristics, "observationWindowDays");
        validateNonNegativeIntegerIfPresent(characteristics, "recentCriticalErrors");
        validateNonNegativeIntegerIfPresent(characteristics, "recentUnexpectedShutdowns");
        validateNonNegativeIntegerIfPresent(characteristics, "recentBsodEvents");
        validateNonNegativeIntegerIfPresent(characteristics, "pendingUpdatesCount");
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
            throw new InvalidAgentMessageException("Windows Health " + key + " must be an integer");
        }
        if (((Number) raw).longValue() < 0) {
            throw new InvalidAgentMessageException("Windows Health " + key + " must not be negative");
        }
    }

    private static void validatePositiveIntegerIfPresent(Map<String, Object> characteristics, String key) {
        if (!characteristics.containsKey(key)) {
            return;
        }
        Object raw = characteristics.get(key);
        if (raw == null) {
            return;
        }
        if (!(raw instanceof Integer || raw instanceof Long)) {
            throw new InvalidAgentMessageException("Windows Health " + key + " must be an integer");
        }
        if (((Number) raw).longValue() <= 0) {
            throw new InvalidAgentMessageException("Windows Health " + key + " must be positive");
        }
    }
}

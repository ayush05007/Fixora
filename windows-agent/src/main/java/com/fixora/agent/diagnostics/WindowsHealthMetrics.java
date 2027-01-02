package com.fixora.agent.diagnostics;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Immutable holder for the agreed Fixora Windows Health metrics.
 * Null values explicitly represent unsupported or unavailable readings
 * (distinct from zero events found).
 */
public record WindowsHealthMetrics(
        String windowsVersion,
        String buildNumber,
        Long systemUptimeSeconds,
        Integer observationWindowDays,
        Integer recentCriticalErrors,
        Integer recentUnexpectedShutdowns,
        Integer recentBsodEvents,
        Integer pendingUpdatesCount
) {
    private static final Pattern BUILD_NUMBER_PATTERN = Pattern.compile("^[0-9]+(\\.[0-9]+)*$");

    public WindowsHealthMetrics {
        if (windowsVersion != null) {
            windowsVersion = windowsVersion.trim();
            if (windowsVersion.isEmpty()) {
                throw new IllegalArgumentException("windowsVersion must not be blank");
            }
        }
        if (buildNumber != null) {
            buildNumber = buildNumber.trim();
            if (buildNumber.isEmpty() || !BUILD_NUMBER_PATTERN.matcher(buildNumber).matches()) {
                throw new IllegalArgumentException("buildNumber must be a valid numeric build string");
            }
        }
        if (systemUptimeSeconds != null && systemUptimeSeconds < 0) {
            throw new IllegalArgumentException("systemUptimeSeconds must not be negative");
        }
        if (observationWindowDays != null && observationWindowDays <= 0) {
            throw new IllegalArgumentException("observationWindowDays must be positive");
        }
        if (recentCriticalErrors != null && recentCriticalErrors < 0) {
            throw new IllegalArgumentException("recentCriticalErrors must not be negative");
        }
        if (recentUnexpectedShutdowns != null && recentUnexpectedShutdowns < 0) {
            throw new IllegalArgumentException("recentUnexpectedShutdowns must not be negative");
        }
        if (recentBsodEvents != null && recentBsodEvents < 0) {
            throw new IllegalArgumentException("recentBsodEvents must not be negative");
        }
        if (pendingUpdatesCount != null && pendingUpdatesCount < 0) {
            throw new IllegalArgumentException("pendingUpdatesCount must not be negative");
        }
    }

    public boolean hasAnyMetric() {
        return windowsVersion != null
                || buildNumber != null
                || systemUptimeSeconds != null
                || recentCriticalErrors != null
                || recentUnexpectedShutdowns != null
                || recentBsodEvents != null
                || pendingUpdatesCount != null;
    }

    public Map<String, Object> toCharacteristicsMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("windowsVersion", windowsVersion);
        map.put("buildNumber", buildNumber);
        map.put("systemUptimeSeconds", systemUptimeSeconds);
        map.put("observationWindowDays", observationWindowDays);
        map.put("recentCriticalErrors", recentCriticalErrors);
        map.put("recentUnexpectedShutdowns", recentUnexpectedShutdowns);
        map.put("recentBsodEvents", recentBsodEvents);
        map.put("pendingUpdatesCount", pendingUpdatesCount);
        return Collections.unmodifiableMap(map);
    }
}

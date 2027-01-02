package com.fixora.agent.diagnostics;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable holder for detected storage drives.
 */
public record StorageMetrics(List<StorageDriveMetrics> drives) {

    public StorageMetrics {
        drives = (drives == null) ? List.of() : List.copyOf(drives);
    }

    public boolean hasAnyDrive() {
        return !drives.isEmpty();
    }

    public Map<String, Object> toCharacteristicsMap() {
        List<Map<String, Object>> driveList = drives.stream()
                .map(StorageDriveMetrics::toCharacteristicsMap)
                .toList();
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("drives", driveList);
        return Collections.unmodifiableMap(map);
    }
}

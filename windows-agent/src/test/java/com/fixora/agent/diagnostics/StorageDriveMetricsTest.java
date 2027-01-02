package com.fixora.agent.diagnostics;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageDriveMetricsTest {

    @Test
    void acceptsValidDriveMetricsAndExplicitNullsForUnsupportedFields() {
        long total = 500_000_000_000L;
        long used = 200_000_000_000L;
        long available = 300_000_000_000L;

        StorageDriveMetrics drive = new StorageDriveMetrics("  C:  ", "SSD", total, used, 40.0, available, null);
        assertEquals("C:", drive.driveName());
        assertEquals("SSD", drive.driveType());
        assertNull(drive.healthStatus());

        StorageMetrics metrics = new StorageMetrics(List.of(drive));
        assertTrue(metrics.hasAnyDrive());
        Map<String, Object> map = metrics.toCharacteristicsMap();
        assertTrue(map.containsKey("drives"));
        assertFalse(map.containsKey("storageUsage"));
    }

    @Test
    void allowsReasonableFilesystemReservedSpaceDifference() {
        long total = 1_000_000_000L;
        long used = 480_000_000L;
        long available = 480_000_000L; // 4% reserved difference

        StorageDriveMetrics drive = new StorageDriveMetrics("D:", null, total, used, 48.0, available, null);
        assertEquals("D:", drive.driveName());
    }

    @Test
    void rejectsInvalidAndInconsistentDriveValues() {
        long total = 1_000_000L;

        assertThrows(IllegalArgumentException.class, () -> new StorageDriveMetrics("   ", "SSD", total, 500_000L, 50.0, 500_000L, null));
        assertThrows(IllegalArgumentException.class, () -> new StorageDriveMetrics("C:", "  ", total, 500_000L, 50.0, 500_000L, null));
        assertThrows(IllegalArgumentException.class, () -> new StorageDriveMetrics("C:", "SSD", 0L, 0L, 0.0, 0L, null));
        assertThrows(IllegalArgumentException.class, () -> new StorageDriveMetrics("C:", "SSD", total, -1L, 0.0, total, null));
        assertThrows(IllegalArgumentException.class, () -> new StorageDriveMetrics("C:", "SSD", total, 0L, 0.0, -1L, null));
        assertThrows(IllegalArgumentException.class, () -> new StorageDriveMetrics("C:", "SSD", total, total + 1, 100.0, 0L, null));
        assertThrows(IllegalArgumentException.class, () -> new StorageDriveMetrics("C:", "SSD", total, 0L, 0.0, total + 1, null));
        assertThrows(IllegalArgumentException.class, () -> new StorageDriveMetrics("C:", "SSD", total, 600_000L, 60.0, 600_000L, null));
        assertThrows(IllegalArgumentException.class, () -> new StorageDriveMetrics("C:", "SSD", total, 200_000L, 20.0, 200_000L, null));
        assertThrows(IllegalArgumentException.class, () -> new StorageDriveMetrics("C:", "SSD", total, 500_000L, -1.0, 500_000L, null));
        assertThrows(IllegalArgumentException.class, () -> new StorageDriveMetrics("C:", "SSD", total, 500_000L, 101.0, 500_000L, null));
        assertThrows(IllegalArgumentException.class, () -> new StorageDriveMetrics("C:", "SSD", total, 500_000L, 90.0, 500_000L, null));
    }
}

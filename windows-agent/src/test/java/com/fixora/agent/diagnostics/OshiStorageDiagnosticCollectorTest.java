package com.fixora.agent.diagnostics;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OshiStorageDiagnosticCollectorTest {

    @Test
    void collectsMountedDrivesOnCurrentMachineWithoutFabricatingHealth() {
        OshiStorageDiagnosticCollector collector = new OshiStorageDiagnosticCollector();
        StorageMetrics metrics = collector.collectStorageMetrics();

        assertTrue(metrics.hasAnyDrive());
        for (StorageDriveMetrics drive : metrics.drives()) {
            assertFalse(drive.driveName().isBlank());
            assertNotNull(drive.totalStorageBytes());
            assertTrue(drive.totalStorageBytes() > 0);
            if (drive.usedStorageBytes() != null && drive.availableStorageBytes() != null) {
                assertEquals(drive.totalStorageBytes(), drive.usedStorageBytes() + drive.availableStorageBytes());
            }
            if (drive.usedPercentage() != null) {
                assertTrue(drive.usedPercentage() >= 0.0 && drive.usedPercentage() <= 100.0);
            }
            // Drive health is never fabricated without S.M.A.R.T. evidence
            assertNull(drive.healthStatus());
        }
    }

    @Test
    void handlesEmptyFileStoresAndDetectsDriveTypesSafely() {
        OshiStorageDiagnosticCollector emptyCollector = new OshiStorageDiagnosticCollector(List::of, List::of);
        assertFalse(emptyCollector.collectStorageMetrics().hasAnyDrive());

        assertEquals("SSD", OshiStorageDiagnosticCollector.detectDriveType("Samsung SSD 980 PRO 1TB"));
        assertEquals("SSD", OshiStorageDiagnosticCollector.detectDriveType("WD Black SN850X NVMe"));
        assertEquals("HDD", OshiStorageDiagnosticCollector.detectDriveType("Seagate BarraCuda HDD 2TB"));
        assertNull(OshiStorageDiagnosticCollector.detectDriveType("Generic Storage Device"));
        assertEquals("C:", OshiStorageDiagnosticCollector.normalizeDriveName("C:\\"));
    }
}

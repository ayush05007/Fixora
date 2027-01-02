package com.fixora.agent.diagnostics;

import oshi.SystemInfo;
import oshi.hardware.HWDiskStore;
import oshi.hardware.HWPartition;
import oshi.software.os.OSFileStore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Collects read-only storage drive metrics using OSHI without inspecting user files.
 * Drive type is reported only when reliably detectable from physical disk metadata;
 * drive health is explicitly reported as {@code null} (unsupported) when S.M.A.R.T.
 * evidence is not available.
 */
public class OshiStorageDiagnosticCollector implements StorageDiagnosticCollector {

    private final Supplier<List<OSFileStore>> fileStoreSupplier;
    private final Supplier<List<HWDiskStore>> diskStoreSupplier;

    public OshiStorageDiagnosticCollector() {
        SystemInfo systemInfo = new SystemInfo();
        this.fileStoreSupplier = () -> systemInfo.getOperatingSystem().getFileSystem().getFileStores();
        this.diskStoreSupplier = () -> systemInfo.getHardware().getDiskStores();
    }

    OshiStorageDiagnosticCollector(
            Supplier<List<OSFileStore>> fileStoreSupplier,
            Supplier<List<HWDiskStore>> diskStoreSupplier
    ) {
        this.fileStoreSupplier = fileStoreSupplier;
        this.diskStoreSupplier = diskStoreSupplier;
    }

    @Override
    public StorageMetrics collectStorageMetrics() {
        List<OSFileStore> fileStores = fileStoreSupplier.get();
        if (fileStores == null || fileStores.isEmpty()) {
            return new StorageMetrics(List.of());
        }

        Map<String, String> mountToDriveType = buildMountToDriveTypeMap(diskStoreSupplier.get());
        List<StorageDriveMetrics> drives = new ArrayList<>();

        for (OSFileStore fs : fileStores) {
            if (fs == null) {
                continue;
            }
            String driveName = normalizeDriveName(fs.getMount());
            if (driveName == null) {
                continue;
            }

            long rawTotal = fs.getTotalSpace();
            if (rawTotal <= 0) {
                continue;
            }

            long rawAvailable = fs.getUsableSpace();
            Long availableBytes = (rawAvailable >= 0 && rawAvailable <= rawTotal) ? rawAvailable : null;
            Long usedBytes = (availableBytes != null) ? (rawTotal - availableBytes) : null;
            Double usedPercentage = (usedBytes != null)
                    ? Math.min(100.0, Math.max(0.0, Math.round(((usedBytes * 100.0) / rawTotal) * 10.0) / 10.0))
                    : null;

            String driveType = mountToDriveType.get(driveName.toUpperCase(Locale.ROOT));

            drives.add(new StorageDriveMetrics(
                    driveName,
                    driveType,
                    rawTotal,
                    usedBytes,
                    usedPercentage,
                    availableBytes,
                    null
            ));
        }

        return new StorageMetrics(drives);
    }

    private Map<String, String> buildMountToDriveTypeMap(List<HWDiskStore> diskStores) {
        Map<String, String> map = new HashMap<>();
        if (diskStores == null) {
            return map;
        }
        for (HWDiskStore disk : diskStores) {
            if (disk == null) {
                continue;
            }
            String detectedType = detectDriveType(disk.getModel());
            if (detectedType == null || disk.getPartitions() == null) {
                continue;
            }
            for (HWPartition partition : disk.getPartitions()) {
                if (partition == null) {
                    continue;
                }
                String mount = normalizeDriveName(partition.getMountPoint());
                if (mount != null) {
                    map.put(mount.toUpperCase(Locale.ROOT), detectedType);
                }
            }
        }
        return map;
    }

    static String detectDriveType(String model) {
        if (model == null || model.isBlank()) {
            return null;
        }
        String upper = model.toUpperCase(Locale.ROOT);
        if (upper.contains("SSD") || upper.contains("NVME")) {
            return "SSD";
        }
        if (upper.contains("HDD")) {
            return "HDD";
        }
        return null;
    }

    static String normalizeDriveName(String mount) {
        if (mount == null || mount.isBlank()) {
            return null;
        }
        String trimmed = mount.trim();
        if (trimmed.length() == 3 && trimmed.charAt(1) == ':' && (trimmed.charAt(2) == '\\' || trimmed.charAt(2) == '/')) {
            return trimmed.substring(0, 2);
        }
        return trimmed;
    }
}

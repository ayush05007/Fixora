package com.fixora.agent.diagnostics;

import oshi.SystemInfo;
import oshi.hardware.PowerSource;

import java.util.List;
import java.util.function.Supplier;

/**
 * Collects read-only battery metrics using OSHI's {@link PowerSource}.
 * Desktop PCs and devices without detectable batteries return an empty metrics object.
 */
public class OshiBatteryDiagnosticCollector implements BatteryDiagnosticCollector {

    private final Supplier<List<PowerSource>> powerSourceSupplier;

    public OshiBatteryDiagnosticCollector() {
        SystemInfo systemInfo = new SystemInfo();
        this.powerSourceSupplier = () -> systemInfo.getHardware().getPowerSources();
    }

    OshiBatteryDiagnosticCollector(Supplier<List<PowerSource>> powerSourceSupplier) {
        this.powerSourceSupplier = powerSourceSupplier;
    }

    @Override
    public BatteryMetrics collectBatteryMetrics() {
        List<PowerSource> sources = powerSourceSupplier.get();
        if (sources == null || sources.isEmpty()) {
            return new BatteryMetrics(null, null, null, null, null);
        }

        PowerSource primary = sources.get(0);
        if (primary == null) {
            return new BatteryMetrics(null, null, null, null, null);
        }

        Double batteryPercentage = readBatteryPercentage(primary);
        String chargingStatus = resolveChargingStatus(primary);

        long rawDesign = primary.getDesignCapacity();
        Long designCapacity = (rawDesign > 0) ? rawDesign : null;

        long rawFullCharge = primary.getMaxCapacity();
        Long fullChargeCapacity = (rawFullCharge > 0) ? rawFullCharge : null;

        Double healthPercent = null;
        if (designCapacity != null && fullChargeCapacity != null) {
            double calculated = Math.round(((fullChargeCapacity * 100.0) / designCapacity) * 10.0) / 10.0;
            healthPercent = Math.min(100.0, Math.max(0.0, calculated));
        }

        return new BatteryMetrics(
                batteryPercentage,
                chargingStatus,
                healthPercent,
                designCapacity,
                fullChargeCapacity
        );
    }

    private Double readBatteryPercentage(PowerSource ps) {
        double fraction = ps.getRemainingCapacityPercent();
        if (Double.isNaN(fraction) || Double.isInfinite(fraction) || fraction < 0.0 || fraction > 1.0) {
            return null;
        }
        double percent = Math.round((fraction * 100.0) * 10.0) / 10.0;
        return Math.min(100.0, Math.max(0.0, percent));
    }

    private String resolveChargingStatus(PowerSource ps) {
        if (ps.isCharging()) {
            return "CHARGING";
        }
        if (ps.isDischarging()) {
            return "DISCHARGING";
        }
        if (ps.isPowerOnLine()) {
            return "NOT_CHARGING";
        }
        return null;
    }
}

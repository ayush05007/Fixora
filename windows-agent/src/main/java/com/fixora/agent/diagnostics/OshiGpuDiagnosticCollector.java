package com.fixora.agent.diagnostics;

import oshi.SystemInfo;
import oshi.hardware.GraphicsCard;

import java.util.Comparator;
import java.util.List;

/**
 * Collects supported GPU inventory metrics via OSHI's {@link GraphicsCard}.
 * OSHI does not natively expose real-time GPU utilisation or shared GPU memory on Windows;
 * those fields are explicitly reported as {@code null} (unsupported) rather than estimated.
 */
public class OshiGpuDiagnosticCollector implements GpuDiagnosticCollector {

    private final List<GraphicsCard> graphicsCards;

    public OshiGpuDiagnosticCollector() {
        this(new SystemInfo().getHardware().getGraphicsCards());
    }

    OshiGpuDiagnosticCollector(List<GraphicsCard> graphicsCards) {
        this.graphicsCards = (graphicsCards == null) ? List.of() : List.copyOf(graphicsCards);
    }

    @Override
    public GpuMetrics collectGpuMetrics() {
        if (graphicsCards.isEmpty()) {
            return new GpuMetrics(null, null, null, null, null);
        }

        GraphicsCard primary = graphicsCards.stream()
                .max(Comparator.comparingLong(GraphicsCard::getVRam))
                .orElse(graphicsCards.get(0));

        String rawName = primary.getName();
        String gpuName = (rawName != null && !rawName.isBlank()) ? rawName.trim() : null;

        String rawVendor = primary.getVendor();
        String manufacturer = (rawVendor != null && !rawVendor.isBlank()) ? rawVendor.trim() : null;

        long rawVram = primary.getVRam();
        Long dedicatedMemoryBytes = (rawVram >= 0) ? rawVram : null;

        // OSHI GraphicsCard does not provide live GPU utilisation or shared GPU memory.
        return new GpuMetrics(gpuName, manufacturer, null, dedicatedMemoryBytes, null);
    }
}

package com.fixora.agent.diagnostics;

import com.fixora.agent.protocol.AgentProtocolEncoder;
import com.fixora.agent.protocol.DiagnosticComponent;
import com.fixora.agent.protocol.StartScanCommand;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Executes supported GPU diagnostics upon receiving START_SCAN and emits
 * protocol updates back to the backend over the authenticated WebSocket connection.
 */
public class GpuScanRunner {

    private static final String NOT_SUPPORTED_MESSAGE = "Not supported on this device";
    private static final double BYTES_PER_GIB = 1024.0 * 1024.0 * 1024.0;

    private final GpuDiagnosticCollector gpuCollector;
    private final AgentProtocolEncoder encoder;
    private final Consumer<String> outboundSender;

    public GpuScanRunner(
            GpuDiagnosticCollector gpuCollector,
            AgentProtocolEncoder encoder,
            Consumer<String> outboundSender
    ) {
        this.gpuCollector = gpuCollector;
        this.encoder = encoder;
        this.outboundSender = outboundSender;
    }

    public void handleStartScan(StartScanCommand command) {
        if (!command.components().contains(DiagnosticComponent.GPU)) {
            return;
        }

        Instant startedAt = Instant.now();
        outboundSender.accept(encoder.encodeComponentStarted(command.scanId(), DiagnosticComponent.GPU, startedAt));

        try {
            GpuMetrics metrics = gpuCollector.collectGpuMetrics();
            Instant completedAt = Instant.now();

            if (!metrics.hasAnyMetric()) {
                outboundSender.accept(encoder.encodeComponentNotSupported(
                        command.scanId(),
                        DiagnosticComponent.GPU,
                        NOT_SUPPORTED_MESSAGE,
                        completedAt
                ));
                return;
            }

            List<String> evidence = buildEvidence(metrics);
            outboundSender.accept(encoder.encodeComponentCompleted(
                    command.scanId(),
                    DiagnosticComponent.GPU,
                    "Completed",
                    metrics.toCharacteristicsMap(),
                    evidence,
                    completedAt
            ));
        } catch (RuntimeException ex) {
            outboundSender.accept(encoder.encodeComponentFailed(
                    command.scanId(),
                    DiagnosticComponent.GPU,
                    "Failed",
                    Instant.now()
            ));
        }
    }

    private List<String> buildEvidence(GpuMetrics metrics) {
        List<String> evidence = new ArrayList<>();
        evidence.add("GPU: " + formatOrUnsupported(metrics.gpuName()));
        evidence.add("Manufacturer: " + formatOrUnsupported(metrics.manufacturer()));
        evidence.add("GPU Utilisation: " + (metrics.gpuUtilizationPercent() != null
                ? metrics.gpuUtilizationPercent() + "%"
                : NOT_SUPPORTED_MESSAGE));
        evidence.add("Dedicated GPU Memory: " + formatBytesOrUnsupported(metrics.dedicatedMemoryBytes()));
        evidence.add("Shared GPU Memory: " + formatBytesOrUnsupported(metrics.sharedMemoryBytes()));
        return evidence;
    }

    private String formatOrUnsupported(String value) {
        return value != null ? value : NOT_SUPPORTED_MESSAGE;
    }

    private String formatBytesOrUnsupported(Long bytes) {
        if (bytes == null) {
            return NOT_SUPPORTED_MESSAGE;
        }
        return String.format(Locale.US, "%.2f GB (%d bytes)", bytes / BYTES_PER_GIB, bytes);
    }
}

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
 * Executes supported RAM diagnostics upon receiving START_SCAN and emits
 * protocol updates back to the backend over the authenticated WebSocket connection.
 */
public class RamScanRunner {

    private static final String NOT_SUPPORTED_MESSAGE = "Not supported on this device";
    private static final double BYTES_PER_GIB = 1024.0 * 1024.0 * 1024.0;

    private final RamDiagnosticCollector ramCollector;
    private final AgentProtocolEncoder encoder;
    private final Consumer<String> outboundSender;

    public RamScanRunner(
            RamDiagnosticCollector ramCollector,
            AgentProtocolEncoder encoder,
            Consumer<String> outboundSender
    ) {
        this.ramCollector = ramCollector;
        this.encoder = encoder;
        this.outboundSender = outboundSender;
    }

    public void handleStartScan(StartScanCommand command) {
        if (!command.components().contains(DiagnosticComponent.RAM)) {
            return;
        }

        Instant startedAt = Instant.now();
        outboundSender.accept(encoder.encodeComponentStarted(command.scanId(), DiagnosticComponent.RAM, startedAt));

        try {
            RamMetrics metrics = ramCollector.collectRamMetrics();
            Instant completedAt = Instant.now();

            if (!metrics.hasAnyMetric()) {
                outboundSender.accept(encoder.encodeComponentNotSupported(
                        command.scanId(),
                        DiagnosticComponent.RAM,
                        NOT_SUPPORTED_MESSAGE,
                        completedAt
                ));
                return;
            }

            List<String> evidence = buildEvidence(metrics);
            outboundSender.accept(encoder.encodeComponentCompleted(
                    command.scanId(),
                    DiagnosticComponent.RAM,
                    "Completed",
                    metrics.toCharacteristicsMap(),
                    evidence,
                    completedAt
            ));
        } catch (RuntimeException ex) {
            outboundSender.accept(encoder.encodeComponentFailed(
                    command.scanId(),
                    DiagnosticComponent.RAM,
                    "Failed",
                    Instant.now()
            ));
        }
    }

    private List<String> buildEvidence(RamMetrics metrics) {
        List<String> evidence = new ArrayList<>();
        evidence.add("Total RAM: " + formatBytesOrUnsupported(metrics.totalMemoryBytes()));
        evidence.add("Used RAM: " + formatBytesOrUnsupported(metrics.usedMemoryBytes()));
        evidence.add("Available RAM: " + formatBytesOrUnsupported(metrics.availableMemoryBytes()));
        evidence.add("RAM Usage: " + (metrics.memoryUsagePercent() != null
                ? metrics.memoryUsagePercent() + "%"
                : NOT_SUPPORTED_MESSAGE));
        return evidence;
    }

    private String formatBytesOrUnsupported(Long bytes) {
        if (bytes == null) {
            return NOT_SUPPORTED_MESSAGE;
        }
        return String.format(Locale.US, "%.2f GB (%d bytes)", bytes / BYTES_PER_GIB, bytes);
    }
}

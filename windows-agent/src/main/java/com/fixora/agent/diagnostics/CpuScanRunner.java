package com.fixora.agent.diagnostics;

import com.fixora.agent.protocol.AgentProtocolEncoder;
import com.fixora.agent.protocol.DiagnosticComponent;
import com.fixora.agent.protocol.StartScanCommand;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Executes supported CPU diagnostics upon receiving START_SCAN and emits
 * protocol updates back to the backend over the authenticated WebSocket connection.
 */
public class CpuScanRunner {

    private static final String NOT_SUPPORTED_MESSAGE = "Not supported on this device";

    private final CpuDiagnosticCollector cpuCollector;
    private final AgentProtocolEncoder encoder;
    private final Consumer<String> outboundSender;

    public CpuScanRunner(
            CpuDiagnosticCollector cpuCollector,
            AgentProtocolEncoder encoder,
            Consumer<String> outboundSender
    ) {
        this.cpuCollector = cpuCollector;
        this.encoder = encoder;
        this.outboundSender = outboundSender;
    }

    public void handleStartScan(StartScanCommand command) {
        if (!command.components().contains(DiagnosticComponent.CPU)) {
            return;
        }

        Instant startedAt = Instant.now();
        outboundSender.accept(encoder.encodeComponentStarted(command.scanId(), DiagnosticComponent.CPU, startedAt));

        try {
            CpuMetrics metrics = cpuCollector.collectCpuMetrics();
            Instant completedAt = Instant.now();

            if (!metrics.hasAnyMetric()) {
                outboundSender.accept(encoder.encodeComponentNotSupported(
                        command.scanId(),
                        DiagnosticComponent.CPU,
                        NOT_SUPPORTED_MESSAGE,
                        completedAt
                ));
                return;
            }

            List<String> evidence = buildEvidence(metrics);
            outboundSender.accept(encoder.encodeComponentCompleted(
                    command.scanId(),
                    DiagnosticComponent.CPU,
                    "Completed",
                    metrics.toCharacteristicsMap(),
                    evidence,
                    completedAt
            ));
        } catch (RuntimeException ex) {
            outboundSender.accept(encoder.encodeComponentFailed(
                    command.scanId(),
                    DiagnosticComponent.CPU,
                    "Failed",
                    Instant.now()
            ));
        }
    }

    private List<String> buildEvidence(CpuMetrics metrics) {
        List<String> evidence = new ArrayList<>();
        evidence.add("Processor: " + formatOrUnsupported(metrics.processorName()));
        evidence.add("CPU Utilisation: " + (metrics.cpuUtilizationPercent() != null
                ? metrics.cpuUtilizationPercent() + "%"
                : NOT_SUPPORTED_MESSAGE));
        evidence.add("Physical Cores: " + formatOrUnsupported(metrics.physicalCores()));
        evidence.add("Logical Processors: " + formatOrUnsupported(metrics.logicalProcessors()));
        return evidence;
    }

    private String formatOrUnsupported(Object value) {
        return value != null ? String.valueOf(value) : NOT_SUPPORTED_MESSAGE;
    }
}

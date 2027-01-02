package com.fixora.agent.diagnostics;

import com.fixora.agent.protocol.AgentProtocolEncoder;
import com.fixora.agent.protocol.DiagnosticComponent;
import com.fixora.agent.protocol.StartScanCommand;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Executes read-only Windows Health diagnostics upon receiving START_SCAN and emits
 * protocol updates back to the backend over the authenticated WebSocket connection.
 */
public class WindowsHealthScanRunner {

    private static final String NOT_SUPPORTED_MESSAGE = "Not supported on this device";

    private final WindowsHealthDiagnosticCollector healthCollector;
    private final AgentProtocolEncoder encoder;
    private final Consumer<String> outboundSender;

    public WindowsHealthScanRunner(
            WindowsHealthDiagnosticCollector healthCollector,
            AgentProtocolEncoder encoder,
            Consumer<String> outboundSender
    ) {
        this.healthCollector = healthCollector;
        this.encoder = encoder;
        this.outboundSender = outboundSender;
    }

    public void handleStartScan(StartScanCommand command) {
        if (!command.components().contains(DiagnosticComponent.WINDOWS_HEALTH)) {
            return;
        }

        Instant startedAt = Instant.now();
        outboundSender.accept(encoder.encodeComponentStarted(
                command.scanId(), DiagnosticComponent.WINDOWS_HEALTH, startedAt
        ));

        try {
            WindowsHealthMetrics metrics = healthCollector.collectWindowsHealthMetrics();
            Instant completedAt = Instant.now();

            if (!metrics.hasAnyMetric()) {
                outboundSender.accept(encoder.encodeComponentNotSupported(
                        command.scanId(),
                        DiagnosticComponent.WINDOWS_HEALTH,
                        NOT_SUPPORTED_MESSAGE,
                        completedAt
                ));
                return;
            }

            List<String> evidence = buildEvidence(metrics);
            outboundSender.accept(encoder.encodeComponentCompleted(
                    command.scanId(),
                    DiagnosticComponent.WINDOWS_HEALTH,
                    "Completed",
                    metrics.toCharacteristicsMap(),
                    evidence,
                    completedAt
            ));
        } catch (RuntimeException ex) {
            outboundSender.accept(encoder.encodeComponentFailed(
                    command.scanId(),
                    DiagnosticComponent.WINDOWS_HEALTH,
                    "Failed",
                    Instant.now()
            ));
        }
    }

    private List<String> buildEvidence(WindowsHealthMetrics metrics) {
        List<String> evidence = new ArrayList<>();
        evidence.add("Windows Version: " + formatOrUnsupported(metrics.windowsVersion()));
        evidence.add("Build Number: " + formatOrUnsupported(metrics.buildNumber()));
        evidence.add("System Uptime (s): " + formatOrUnsupported(metrics.systemUptimeSeconds()));
        evidence.add("Critical System Errors (7d): " + formatOrUnsupported(metrics.recentCriticalErrors()));
        evidence.add("Unexpected Shutdowns (7d): " + formatOrUnsupported(metrics.recentUnexpectedShutdowns()));
        evidence.add("Blue Screen Events (7d): " + formatOrUnsupported(metrics.recentBsodEvents()));
        evidence.add("Pending Windows Updates: " + formatOrUnsupported(metrics.pendingUpdatesCount()));
        return evidence;
    }

    private String formatOrUnsupported(Object value) {
        return (value != null) ? String.valueOf(value) : NOT_SUPPORTED_MESSAGE;
    }
}

package com.fixora.agent.diagnostics;

import com.fixora.agent.protocol.AgentProtocolEncoder;
import com.fixora.agent.protocol.DiagnosticComponent;
import com.fixora.agent.protocol.StartScanCommand;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Executes read-only battery diagnostics upon receiving START_SCAN and emits
 * protocol updates back to the backend over the authenticated WebSocket connection.
 */
public class BatteryScanRunner {

    private static final String NOT_SUPPORTED_MESSAGE = "Not supported on this device";

    private final BatteryDiagnosticCollector batteryCollector;
    private final AgentProtocolEncoder encoder;
    private final Consumer<String> outboundSender;

    public BatteryScanRunner(
            BatteryDiagnosticCollector batteryCollector,
            AgentProtocolEncoder encoder,
            Consumer<String> outboundSender
    ) {
        this.batteryCollector = batteryCollector;
        this.encoder = encoder;
        this.outboundSender = outboundSender;
    }

    public void handleStartScan(StartScanCommand command) {
        if (!command.components().contains(DiagnosticComponent.BATTERY)) {
            return;
        }

        Instant startedAt = Instant.now();
        outboundSender.accept(encoder.encodeComponentStarted(command.scanId(), DiagnosticComponent.BATTERY, startedAt));

        try {
            BatteryMetrics metrics = batteryCollector.collectBatteryMetrics();
            Instant completedAt = Instant.now();

            if (!metrics.hasAnyMetric()) {
                outboundSender.accept(encoder.encodeComponentNotSupported(
                        command.scanId(),
                        DiagnosticComponent.BATTERY,
                        NOT_SUPPORTED_MESSAGE,
                        completedAt
                ));
                return;
            }

            List<String> evidence = buildEvidence(metrics);
            outboundSender.accept(encoder.encodeComponentCompleted(
                    command.scanId(),
                    DiagnosticComponent.BATTERY,
                    "Completed",
                    metrics.toCharacteristicsMap(),
                    evidence,
                    completedAt
            ));
        } catch (RuntimeException ex) {
            outboundSender.accept(encoder.encodeComponentFailed(
                    command.scanId(),
                    DiagnosticComponent.BATTERY,
                    "Failed",
                    Instant.now()
            ));
        }
    }

    private List<String> buildEvidence(BatteryMetrics metrics) {
        List<String> evidence = new ArrayList<>();
        evidence.add("Battery Level: " + formatPercentOrUnsupported(metrics.batteryPercentage()));
        evidence.add("Charging Status: " + (metrics.chargingStatus() != null
                ? metrics.chargingStatus()
                : NOT_SUPPORTED_MESSAGE));
        evidence.add("Battery Health: " + formatPercentOrUnsupported(metrics.batteryHealthPercent()));
        evidence.add("Design Capacity: " + formatCapacityOrUnsupported(metrics.designCapacity()));
        evidence.add("Full-Charge Capacity: " + formatCapacityOrUnsupported(metrics.fullChargeCapacity()));
        return evidence;
    }

    private String formatPercentOrUnsupported(Double value) {
        return (value != null) ? value + "%" : NOT_SUPPORTED_MESSAGE;
    }

    private String formatCapacityOrUnsupported(Long value) {
        return (value != null) ? String.valueOf(value) : NOT_SUPPORTED_MESSAGE;
    }
}

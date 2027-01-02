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
 * Executes read-only storage diagnostics upon receiving START_SCAN and emits
 * protocol updates back to the backend over the authenticated WebSocket connection.
 */
public class StorageScanRunner {

    private static final String NOT_SUPPORTED_MESSAGE = "Not supported on this device";
    private static final double BYTES_PER_GIB = 1024.0 * 1024.0 * 1024.0;

    private final StorageDiagnosticCollector storageCollector;
    private final AgentProtocolEncoder encoder;
    private final Consumer<String> outboundSender;

    public StorageScanRunner(
            StorageDiagnosticCollector storageCollector,
            AgentProtocolEncoder encoder,
            Consumer<String> outboundSender
    ) {
        this.storageCollector = storageCollector;
        this.encoder = encoder;
        this.outboundSender = outboundSender;
    }

    public void handleStartScan(StartScanCommand command) {
        if (!command.components().contains(DiagnosticComponent.STORAGE)) {
            return;
        }

        Instant startedAt = Instant.now();
        outboundSender.accept(encoder.encodeComponentStarted(command.scanId(), DiagnosticComponent.STORAGE, startedAt));

        try {
            StorageMetrics metrics = storageCollector.collectStorageMetrics();
            Instant completedAt = Instant.now();

            if (!metrics.hasAnyDrive()) {
                outboundSender.accept(encoder.encodeComponentNotSupported(
                        command.scanId(),
                        DiagnosticComponent.STORAGE,
                        NOT_SUPPORTED_MESSAGE,
                        completedAt
                ));
                return;
            }

            List<String> evidence = buildEvidence(metrics);
            outboundSender.accept(encoder.encodeComponentCompleted(
                    command.scanId(),
                    DiagnosticComponent.STORAGE,
                    "Completed",
                    metrics.toCharacteristicsMap(),
                    evidence,
                    completedAt
            ));
        } catch (RuntimeException ex) {
            outboundSender.accept(encoder.encodeComponentFailed(
                    command.scanId(),
                    DiagnosticComponent.STORAGE,
                    "Failed",
                    Instant.now()
            ));
        }
    }

    private List<String> buildEvidence(StorageMetrics metrics) {
        List<String> evidence = new ArrayList<>();
        for (StorageDriveMetrics drive : metrics.drives()) {
            String typeLabel = (drive.driveType() != null) ? drive.driveType() : NOT_SUPPORTED_MESSAGE;
            String usedLabel = (drive.usedStorageBytes() != null && drive.usedPercentage() != null)
                    ? formatBytes(drive.usedStorageBytes()) + " (" + drive.usedPercentage() + "%)"
                    : NOT_SUPPORTED_MESSAGE;
            String healthLabel = (drive.healthStatus() != null) ? drive.healthStatus() : NOT_SUPPORTED_MESSAGE;

            evidence.add(String.format(
                    Locale.US,
                    "Drive %s | Type: %s | Total: %s | Used: %s | Available: %s | Health: %s",
                    drive.driveName(),
                    typeLabel,
                    formatBytesOrUnsupported(drive.totalStorageBytes()),
                    usedLabel,
                    formatBytesOrUnsupported(drive.availableStorageBytes()),
                    healthLabel
            ));
        }
        return evidence;
    }

    private String formatBytesOrUnsupported(Long bytes) {
        return (bytes != null) ? formatBytes(bytes) : NOT_SUPPORTED_MESSAGE;
    }

    private String formatBytes(long bytes) {
        return String.format(Locale.US, "%.2f GB", bytes / BYTES_PER_GIB);
    }
}

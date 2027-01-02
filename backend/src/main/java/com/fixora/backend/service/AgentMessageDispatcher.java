package com.fixora.backend.service;

import com.fixora.backend.dto.AgentConnectionState;
import com.fixora.backend.dto.AgentConnectionStatus;
import com.fixora.backend.dto.AgentMessageEnvelope;
import com.fixora.backend.dto.AgentMessagePayload;
import com.fixora.backend.dto.AgentMessageType;
import com.fixora.backend.dto.ComponentCompletedPayload;
import com.fixora.backend.dto.ComponentDiagnosticResult;
import com.fixora.backend.dto.ComponentFailedPayload;
import com.fixora.backend.dto.ComponentNotSupportedPayload;
import com.fixora.backend.dto.ComponentProgressPayload;
import com.fixora.backend.dto.ComponentStartedPayload;
import com.fixora.backend.dto.ComponentStatus;
import com.fixora.backend.dto.DiagnosticComponent;
import com.fixora.backend.dto.DiagnosticStatus;
import com.fixora.backend.dto.ScanProgress;
import com.fixora.backend.dto.ScanRequest;
import com.fixora.backend.dto.ScanResponse;
import com.fixora.backend.dto.ScanStatus;
import com.fixora.backend.dto.StartScanPayload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Coordinates outgoing START_SCAN commands and incoming Agent diagnostic updates
 * while enforcing scan correlation, deduplication, and terminal-state invariants.
 */
@Service
public class AgentMessageDispatcher {

    private static final Logger log = LoggerFactory.getLogger(AgentMessageDispatcher.class);

    private final AgentConnectionService agentConnectionService;
    private final ActiveScanTracker activeScanTracker;
    private final MessageDeduplicationTracker deduplicationTracker;
    private final AgentMessageCodec messageCodec;
    private final AgentSessionSender sessionSender;

    public AgentMessageDispatcher(
            AgentConnectionService agentConnectionService,
            ActiveScanTracker activeScanTracker,
            MessageDeduplicationTracker deduplicationTracker,
            AgentMessageCodec messageCodec,
            AgentSessionSender sessionSender
    ) {
        this.agentConnectionService = Objects.requireNonNull(agentConnectionService);
        this.activeScanTracker = Objects.requireNonNull(activeScanTracker);
        this.deduplicationTracker = Objects.requireNonNull(deduplicationTracker);
        this.messageCodec = Objects.requireNonNull(messageCodec);
        this.sessionSender = Objects.requireNonNull(sessionSender);
    }

    public synchronized ScanResponse dispatchStartScan(ScanRequest request) {
        Objects.requireNonNull(request, "Scan request must not be null");

        AgentConnectionStatus connectionStatus = agentConnectionService.getStatus();
        if (connectionStatus.state() != AgentConnectionState.CONNECTED || connectionStatus.sessionId() == null) {
            throw new DiagnosticService.AgentDisconnectedException(DiagnosticService.AGENT_DISCONNECTED_MESSAGE);
        }

        if (activeScanTracker.hasActiveScan()) {
            throw new DiagnosticService.ScanAlreadyRunningException("A diagnostic scan is already in progress.");
        }

        Instant now = Instant.now();
        UUID scanId = UUID.randomUUID();
        List<ComponentDiagnosticResult> initialResults = request.components().stream()
                .map(ComponentDiagnosticResult::pending)
                .toList();

        ScanResponse initialScan = new ScanResponse(
                scanId,
                new DiagnosticStatus(ScanStatus.PENDING, ScanStatus.PENDING.getDisplayLabel(), now),
                ScanProgress.fromResults(initialResults),
                initialResults,
                now,
                null
        );

        AgentMessageEnvelope startMessage = new AgentMessageEnvelope(
                AgentMessageType.START_SCAN,
                UUID.randomUUID(),
                scanId,
                now,
                new StartScanPayload(request.components())
        );
        String json = messageCodec.encode(startMessage);

        deduplicationTracker.reset();
        activeScanTracker.setActiveScan(initialScan);

        try {
            sessionSender.sendToSession(connectionStatus.sessionId(), json);
        } catch (IOException | IllegalStateException ex) {
            log.warn("Failed to dispatch START_SCAN for scanId={}", scanId);
            activeScanTracker.interruptActiveScan(Instant.now());
            throw new DiagnosticService.AgentDisconnectedException(DiagnosticService.AGENT_DISCONNECTED_MESSAGE);
        }

        return initialScan;
    }

    public synchronized Optional<ScanResponse> handleIncoming(AgentMessageEnvelope envelope) {
        Objects.requireNonNull(envelope, "envelope must not be null");

        if (envelope.type().getDirection() != AgentMessageType.Direction.AGENT_TO_BACKEND) {
            log.warn("Ignoring non-agent inbound message type={}", envelope.type());
            return Optional.empty();
        }

        if (!deduplicationTracker.markIfNew(envelope.messageId())) {
            log.debug("Ignoring duplicate agent messageId={}", envelope.messageId());
            return Optional.empty();
        }

        return activeScanTracker.updateIfActive(envelope.scanId(), current -> applyUpdate(current, envelope));
    }

    private ScanResponse applyUpdate(ScanResponse current, AgentMessageEnvelope envelope) {
        DiagnosticComponent targetComponent = extractComponent(envelope.payload());

        int targetIndex = -1;
        for (int i = 0; i < current.results().size(); i++) {
            if (current.results().get(i).component() == targetComponent) {
                targetIndex = i;
                break;
            }
        }
        if (targetIndex < 0) {
            log.warn("Ignoring update for component={} not in active scanId={}", targetComponent, current.scanId());
            return null;
        }

        ComponentDiagnosticResult existing = current.results().get(targetIndex);
        if (existing.status().isTerminal()) {
            log.debug("Ignoring regression update for already-terminal component={} status={}",
                    targetComponent, existing.status());
            return null;
        }

        ComponentDiagnosticResult updatedComponent = transitionComponent(existing, envelope);
        if (updatedComponent == null) {
            return null;
        }

        List<ComponentDiagnosticResult> updatedResults = new ArrayList<>(current.results());
        updatedResults.set(targetIndex, updatedComponent);

        ScanProgress progress = ScanProgress.fromResults(updatedResults);
        ScanStatus overallState = ScanResponse.resolveOverallStatus(updatedResults);
        Instant updatedAt = envelope.timestamp().isBefore(current.createdAt())
                ? current.createdAt()
                : envelope.timestamp();
        Instant completedAt = (overallState == ScanStatus.COMPLETED) ? updatedAt : null;

        DiagnosticStatus overallStatus = new DiagnosticStatus(
                overallState,
                overallState.getDisplayLabel(),
                updatedAt
        );

        return new ScanResponse(
                current.scanId(),
                overallStatus,
                progress,
                updatedResults,
                current.createdAt(),
                completedAt
        );
    }

    private ComponentDiagnosticResult transitionComponent(
            ComponentDiagnosticResult existing,
            AgentMessageEnvelope envelope
    ) {
        AgentMessagePayload payload = envelope.payload();

        return switch (payload) {
            case ComponentStartedPayload started -> {
                if (existing.status() != ComponentStatus.PENDING) {
                    yield null;
                }
                yield new ComponentDiagnosticResult(
                        existing.component(),
                        ComponentStatus.RUNNING,
                        ComponentStatus.RUNNING.getDisplayLabel(),
                        null,
                        List.of(),
                        started.startedAt(),
                        null,
                        null
                );
            }
            case ComponentProgressPayload progress -> {
                Instant startedAt = (existing.startedAt() != null) ? existing.startedAt() : envelope.timestamp();
                String summary = (progress.statusNote() != null && !progress.statusNote().isBlank())
                        ? progress.statusNote()
                        : ComponentStatus.RUNNING.getDisplayLabel();
                yield new ComponentDiagnosticResult(
                        existing.component(),
                        ComponentStatus.RUNNING,
                        summary,
                        null,
                        List.of(),
                        startedAt,
                        null,
                        null
                );
            }
            case ComponentCompletedPayload completed -> {
                if (completed.component() == DiagnosticComponent.CPU) {
                    CpuCharacteristicsValidator.validate(completed.characteristics());
                } else if (completed.component() == DiagnosticComponent.RAM) {
                    RamCharacteristicsValidator.validate(completed.characteristics());
                } else if (completed.component() == DiagnosticComponent.GPU) {
                    GpuCharacteristicsValidator.validate(completed.characteristics());
                } else if (completed.component() == DiagnosticComponent.STORAGE) {
                    StorageCharacteristicsValidator.validate(completed.characteristics());
                } else if (completed.component() == DiagnosticComponent.BATTERY) {
                    BatteryCharacteristicsValidator.validate(completed.characteristics());
                } else if (completed.component() == DiagnosticComponent.WINDOWS_HEALTH) {
                    WindowsHealthCharacteristicsValidator.validate(completed.characteristics());
                }
                Instant completedAt = clampCompletedAt(existing.startedAt(), completed.completedAt());
                yield new ComponentDiagnosticResult(
                        existing.component(),
                        ComponentStatus.COMPLETED,
                        completed.summary(),
                        completed.characteristics(),
                        completed.evidence(),
                        existing.startedAt(),
                        completedAt,
                        null
                );
            }
            case ComponentFailedPayload failed -> {
                Instant completedAt = clampCompletedAt(existing.startedAt(), failed.completedAt());
                yield new ComponentDiagnosticResult(
                        existing.component(),
                        ComponentStatus.FAILED,
                        failed.summary(),
                        null,
                        List.of(),
                        existing.startedAt(),
                        completedAt,
                        null
                );
            }
            case ComponentNotSupportedPayload notSupported -> {
                Instant completedAt = clampCompletedAt(existing.startedAt(), notSupported.completedAt());
                yield new ComponentDiagnosticResult(
                        existing.component(),
                        ComponentStatus.NOT_SUPPORTED,
                        notSupported.summary(),
                        null,
                        List.of(),
                        existing.startedAt(),
                        completedAt,
                        null
                );
            }
            case StartScanPayload ignored -> null;
        };
    }

    private Instant clampCompletedAt(Instant startedAt, Instant completedAt) {
        if (startedAt != null && completedAt.isBefore(startedAt)) {
            return startedAt;
        }
        return completedAt;
    }

    private DiagnosticComponent extractComponent(AgentMessagePayload payload) {
        return switch (payload) {
            case ComponentStartedPayload p -> p.component();
            case ComponentProgressPayload p -> p.component();
            case ComponentCompletedPayload p -> p.component();
            case ComponentFailedPayload p -> p.component();
            case ComponentNotSupportedPayload p -> p.component();
            case StartScanPayload ignored ->
                    throw new IllegalStateException("Unexpected StartScanPayload for component update");
        };
    }
}

package com.fixora.backend.controller;

import com.fixora.backend.dto.AgentMessageEnvelope;
import com.fixora.backend.dto.AgentMessageType;
import com.fixora.backend.dto.ComponentCompletedPayload;
import com.fixora.backend.dto.ComponentDiagnosticResult;
import com.fixora.backend.dto.ComponentFailedPayload;
import com.fixora.backend.dto.ComponentNotSupportedPayload;
import com.fixora.backend.dto.ComponentProgressPayload;
import com.fixora.backend.dto.ComponentStartedPayload;
import com.fixora.backend.dto.DiagnosticComponent;
import com.fixora.backend.dto.DiagnosticStatus;
import com.fixora.backend.dto.ScanProgress;
import com.fixora.backend.dto.ScanRequest;
import com.fixora.backend.dto.ScanResponse;
import com.fixora.backend.dto.ScanStatus;
import com.fixora.backend.service.ActiveScanTracker;
import com.fixora.backend.service.AgentConnectionService;
import com.fixora.backend.service.AgentMessageCodec;
import com.fixora.backend.service.AgentMessageDispatcher;
import com.fixora.backend.service.AgentSessionSender;
import com.fixora.backend.service.DiagnosticService;
import com.fixora.backend.service.MessageDeduplicationTracker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DiagnosticController.class)
@Import({
        DiagnosticService.class,
        AgentMessageDispatcher.class,
        AgentConnectionService.class,
        ActiveScanTracker.class,
        MessageDeduplicationTracker.class,
        AgentMessageCodec.class,
        DiagnosticControllerTest.TestSenderConfig.class
})
class DiagnosticControllerTest {

    private static final String TEST_SESSION_ID = "test-session";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AgentConnectionService agentConnectionService;

    @Autowired
    private ActiveScanTracker activeScanTracker;

    @Autowired
    private AgentMessageDispatcher agentMessageDispatcher;

    @Autowired
    private List<String> dispatchedMessages;

    @TestConfiguration
    static class TestSenderConfig {
        @Bean
        List<String> dispatchedMessages() {
            return new ArrayList<>();
        }

        @Bean
        AgentSessionSender agentSessionSender(List<String> dispatchedMessages) {
            return (sessionId, rawJson) -> dispatchedMessages.add(rawJson);
        }
    }

    @AfterEach
    void tearDown() {
        agentConnectionService.markDisconnected(TEST_SESSION_ID);
        activeScanTracker.clear();
        dispatchedMessages.clear();
    }

    @Test
    void scanRequestReturnsServiceUnavailableWhenAgentIsDisconnected() throws Exception {
        String body = """
                {
                  "components": ["CPU", "RAM", "STORAGE", "GPU", "BATTERY", "WINDOWS_HEALTH"]
                }
                """;

        mockMvc.perform(post("/api/diagnostics/scan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("Service Unavailable"))
                .andExpect(jsonPath("$.message").value(DiagnosticService.AGENT_DISCONNECTED_MESSAGE));
    }

    @Test
    void comprehensiveScanRequestDispatchesStartScanAndReturnsAccepted() throws Exception {
        agentConnectionService.markConnected(TEST_SESSION_ID);

        String body = """
                {
                  "components": ["CPU", "RAM", "STORAGE", "GPU", "BATTERY", "WINDOWS_HEALTH"]
                }
                """;

        mockMvc.perform(post("/api/diagnostics/scan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.scanId").isNotEmpty())
                .andExpect(jsonPath("$.status.state").value("PENDING"))
                .andExpect(jsonPath("$.progress.totalCategories").value(6))
                .andExpect(jsonPath("$.progress.finishedCategories").value(0))
                .andExpect(jsonPath("$.results.length()").value(6))
                .andExpect(jsonPath("$.results[0].component").value("CPU"))
                .andExpect(jsonPath("$.results[5].component").value("WINDOWS_HEALTH"));

        assertEquals(1, dispatchedMessages.size());
        assertTrue(dispatchedMessages.get(0).contains("\"type\":\"START_SCAN\""));
    }

    @Test
    void individualComponentScanRequestDispatchesStartScanAndReturnsAccepted() throws Exception {
        agentConnectionService.markConnected(TEST_SESSION_ID);

        String body = """
                {
                  "components": ["GPU"]
                }
                """;

        mockMvc.perform(post("/api/diagnostics/scan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.scanId").isNotEmpty())
                .andExpect(jsonPath("$.status.state").value("PENDING"))
                .andExpect(jsonPath("$.progress.totalCategories").value(1))
                .andExpect(jsonPath("$.results.length()").value(1))
                .andExpect(jsonPath("$.results[0].component").value("GPU"));

        assertEquals(1, dispatchedMessages.size());
        assertTrue(dispatchedMessages.get(0).contains("\"type\":\"START_SCAN\""));
    }

    @Test
    void rejectsSecondScanWhileScanIsAlreadyRunning() throws Exception {
        agentConnectionService.markConnected(TEST_SESSION_ID);

        mockMvc.perform(post("/api/diagnostics/scan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"components\": [\"CPU\"]}"))
                .andExpect(status().isAccepted());

        mockMvc.perform(post("/api/diagnostics/scan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"components\": [\"RAM\"]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"));
    }

    @Test
    void emptyComponentsListReturnsBadRequest() throws Exception {
        String body = """
                {
                  "components": []
                }
                """;

        mockMvc.perform(post("/api/diagnostics/scan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("At least one diagnostic component must be requested"));
    }

    @Test
    void nullOrMissingComponentsReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/diagnostics/scan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("At least one diagnostic component must be requested"));

        mockMvc.perform(post("/api/diagnostics/scan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"components\": null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("At least one diagnostic component must be requested"));
    }

    @Test
    void duplicateComponentsReturnsBadRequest() throws Exception {
        String body = """
                {
                  "components": ["CPU", "CPU"]
                }
                """;

        mockMvc.perform(post("/api/diagnostics/scan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Duplicate diagnostic component requested: CPU"));
    }

    @Test
    void nullElementInComponentsReturnsBadRequest() throws Exception {
        String body = """
                {
                  "components": ["CPU", null]
                }
                """;

        mockMvc.perform(post("/api/diagnostics/scan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Diagnostic component must not be null"));
    }

    @Test
    void unknownComponentOrMalformedJsonReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/diagnostics/scan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"components\": [\"UNKNOWN\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid scan request payload"));

        mockMvc.perform(post("/api/diagnostics/scan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid scan request payload"));
    }

    @Test
    void getScanStatusReturnsRunningComprehensiveScanWithProgressUpdates() throws Exception {
        agentConnectionService.markConnected(TEST_SESSION_ID);
        ScanResponse initial = agentMessageDispatcher.dispatchStartScan(ScanRequest.comprehensive());
        UUID scanId = initial.scanId();
        Instant t0 = initial.createdAt();

        agentMessageDispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_STARTED, UUID.randomUUID(), scanId, t0.plusSeconds(1),
                new ComponentStartedPayload(DiagnosticComponent.CPU, t0.plusSeconds(1))
        ));
        agentMessageDispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_PROGRESS, UUID.randomUUID(), scanId, t0.plusSeconds(2),
                new ComponentProgressPayload(DiagnosticComponent.CPU, 50, "Checking clock speeds")
        ));

        mockMvc.perform(get("/api/diagnostics/scan/{scanId}", scanId))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.scanId").value(scanId.toString()))
                .andExpect(jsonPath("$.status.state").value("RUNNING"))
                .andExpect(jsonPath("$.progress.totalCategories").value(6))
                .andExpect(jsonPath("$.progress.runningCategories").value(1))
                .andExpect(jsonPath("$.progress.finishedCategories").value(0))
                .andExpect(jsonPath("$.results[0].component").value("CPU"))
                .andExpect(jsonPath("$.results[0].status").value("RUNNING"))
                .andExpect(jsonPath("$.results[0].summary").value("Checking clock speeds"));
    }

    @Test
    void getScanStatusReturnsCompletedScanWithCollectedFailedAndUnsupportedResults() throws Exception {
        agentConnectionService.markConnected(TEST_SESSION_ID);
        ScanResponse initial = agentMessageDispatcher.dispatchStartScan(new ScanRequest(List.of(
                DiagnosticComponent.CPU,
                DiagnosticComponent.GPU,
                DiagnosticComponent.BATTERY
        )));
        UUID scanId = initial.scanId();
        Instant t0 = initial.createdAt();

        agentMessageDispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_COMPLETED, UUID.randomUUID(), scanId, t0.plusSeconds(2),
                new ComponentCompletedPayload(
                        DiagnosticComponent.CPU,
                        "Completed",
                        Map.of("cores", 8),
                        List.of("Observed 8 physical cores"),
                        t0.plusSeconds(2)
                )
        ));
        agentMessageDispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_FAILED, UUID.randomUUID(), scanId, t0.plusSeconds(3),
                new ComponentFailedPayload(DiagnosticComponent.GPU, "Failed", t0.plusSeconds(3))
        ));
        agentMessageDispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_NOT_SUPPORTED, UUID.randomUUID(), scanId, t0.plusSeconds(4),
                new ComponentNotSupportedPayload(DiagnosticComponent.BATTERY, "Not supported on this device", t0.plusSeconds(4))
        ));

        mockMvc.perform(get("/api/diagnostics/scan/{scanId}", scanId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scanId").value(scanId.toString()))
                .andExpect(jsonPath("$.status.state").value("COMPLETED"))
                .andExpect(jsonPath("$.progress.totalCategories").value(3))
                .andExpect(jsonPath("$.progress.finishedCategories").value(3))
                .andExpect(jsonPath("$.progress.percentComplete").value(100))
                .andExpect(jsonPath("$.results[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$.results[0].characteristics.cores").value(8))
                .andExpect(jsonPath("$.results[0].evidence[0]").value("Observed 8 physical cores"))
                .andExpect(jsonPath("$.results[1].status").value("FAILED"))
                .andExpect(jsonPath("$.results[1].characteristics").doesNotExist())
                .andExpect(jsonPath("$.results[2].status").value("NOT_SUPPORTED"))
                .andExpect(jsonPath("$.results[2].summary").value("Not supported on this device"))
                .andExpect(jsonPath("$.completedAt").isNotEmpty());
    }

    @Test
    void getScanStatusReturnsInterruptedAndFailedScanStates() throws Exception {
        agentConnectionService.markConnected(TEST_SESSION_ID);
        ScanResponse initial = agentMessageDispatcher.dispatchStartScan(new ScanRequest(List.of(
                DiagnosticComponent.CPU,
                DiagnosticComponent.RAM
        )));
        UUID scanId = initial.scanId();
        Instant t0 = initial.createdAt();

        agentMessageDispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_COMPLETED, UUID.randomUUID(), scanId, t0.plusSeconds(1),
                new ComponentCompletedPayload(DiagnosticComponent.CPU, "Completed", Map.of("cores", 8), List.of(), t0.plusSeconds(1))
        ));

        agentConnectionService.markDisconnected(TEST_SESSION_ID);

        mockMvc.perform(get("/api/diagnostics/scan/{scanId}", scanId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status.state").value("INTERRUPTED"))
                .andExpect(jsonPath("$.results[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$.results[1].status").value("FAILED"));

        UUID failedScanId = UUID.randomUUID();
        List<ComponentDiagnosticResult> pending = List.of(ComponentDiagnosticResult.pending(DiagnosticComponent.STORAGE));
        activeScanTracker.setActiveScan(new ScanResponse(
                failedScanId,
                new DiagnosticStatus(ScanStatus.FAILED, "Failed", t0.plusSeconds(5)),
                ScanProgress.fromResults(pending),
                pending,
                t0.plusSeconds(5),
                t0.plusSeconds(6)
        ));

        mockMvc.perform(get("/api/diagnostics/scan/{scanId}", failedScanId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scanId").value(failedScanId.toString()))
                .andExpect(jsonPath("$.status.state").value("FAILED"));
    }

    @Test
    void getScanStatusReturnsNotFoundForUnknownAndStaleScanIdsAndBadRequestForInvalidUuid() throws Exception {
        // Unknown scanId when idle
        mockMvc.perform(get("/api/diagnostics/scan/{scanId}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"));

        // Stale scanId replaced by a newer scan
        agentConnectionService.markConnected(TEST_SESSION_ID);
        ScanResponse first = agentMessageDispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.CPU)));
        Instant t0 = first.createdAt();
        agentMessageDispatcher.handleIncoming(new AgentMessageEnvelope(
                AgentMessageType.COMPONENT_COMPLETED, UUID.randomUUID(), first.scanId(), t0.plusSeconds(1),
                new ComponentCompletedPayload(DiagnosticComponent.CPU, "Completed", null, List.of(), t0.plusSeconds(1))
        ));

        ScanResponse second = agentMessageDispatcher.dispatchStartScan(new ScanRequest(List.of(DiagnosticComponent.GPU)));

        mockMvc.perform(get("/api/diagnostics/scan/{scanId}", first.scanId()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        mockMvc.perform(get("/api/diagnostics/scan/{scanId}", second.scanId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scanId").value(second.scanId().toString()))
                .andExpect(jsonPath("$.results[0].component").value("GPU"));

        // Malformed UUID path variable
        mockMvc.perform(get("/api/diagnostics/scan/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid scanId format"));
    }
}

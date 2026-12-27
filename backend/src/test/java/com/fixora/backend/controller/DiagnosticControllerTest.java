package com.fixora.backend.controller;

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

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
}

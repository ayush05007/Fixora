package com.fixora.backend.controller;

import com.fixora.backend.service.ActiveScanTracker;
import com.fixora.backend.service.AgentConnectionService;
import com.fixora.backend.service.DiagnosticService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DiagnosticController.class)
@Import({DiagnosticService.class, AgentConnectionService.class, ActiveScanTracker.class})
class DiagnosticControllerTest {

    private static final String TEST_SESSION_ID = "test-session";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AgentConnectionService agentConnectionService;

    @AfterEach
    void tearDown() {
        agentConnectionService.markDisconnected(TEST_SESSION_ID);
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
    void comprehensiveScanRequestReturnsNotImplementedWithAllSixComponents() throws Exception {
        agentConnectionService.markConnected(TEST_SESSION_ID);

        String body = """
                {
                  "components": ["CPU", "RAM", "STORAGE", "GPU", "BATTERY", "WINDOWS_HEALTH"]
                }
                """;

        mockMvc.perform(post("/api/diagnostics/scan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotImplemented())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value("NOT_IMPLEMENTED"))
                .andExpect(jsonPath("$.message").value(DiagnosticService.AGENT_NOT_IMPLEMENTED_MESSAGE))
                .andExpect(jsonPath("$.comprehensive").value(true))
                .andExpect(jsonPath("$.requestedComponents.length()").value(6))
                .andExpect(jsonPath("$.requestedComponents[0]").value("CPU"))
                .andExpect(jsonPath("$.requestedComponents[5]").value("WINDOWS_HEALTH"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Test
    void individualComponentScanRequestReturnsNotImplementedWithRequestedComponent() throws Exception {
        agentConnectionService.markConnected(TEST_SESSION_ID);

        String body = """
                {
                  "components": ["GPU"]
                }
                """;

        mockMvc.perform(post("/api/diagnostics/scan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotImplemented())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value("NOT_IMPLEMENTED"))
                .andExpect(jsonPath("$.comprehensive").value(false))
                .andExpect(jsonPath("$.requestedComponents.length()").value(1))
                .andExpect(jsonPath("$.requestedComponents[0]").value("GPU"));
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

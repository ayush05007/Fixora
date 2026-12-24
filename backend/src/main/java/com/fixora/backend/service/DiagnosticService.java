package com.fixora.backend.service;

import com.fixora.backend.dto.DiagnosticUnavailableResponse;
import com.fixora.backend.dto.ScanRequest;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
public class DiagnosticService {

    public static final String AGENT_NOT_IMPLEMENTED_MESSAGE =
            "Diagnostic execution is not available yet because the Windows Diagnostic Agent has not been implemented.";

    public DiagnosticUnavailableResponse requestScan(ScanRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Scan request must not be null");
        }
        return new DiagnosticUnavailableResponse(
                "NOT_IMPLEMENTED",
                AGENT_NOT_IMPLEMENTED_MESSAGE,
                request.components(),
                request.isComprehensive(),
                Instant.now()
        );
    }
}

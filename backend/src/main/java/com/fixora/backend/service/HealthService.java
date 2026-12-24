package com.fixora.backend.service;

import com.fixora.backend.dto.HealthResponse;
import org.springframework.stereotype.Service;

@Service
public class HealthService {

    public HealthResponse getHealthStatus() {
        return new HealthResponse("UP", "fixora-backend");
    }
}

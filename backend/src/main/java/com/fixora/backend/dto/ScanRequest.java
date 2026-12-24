package com.fixora.backend.dto;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public record ScanRequest(List<DiagnosticComponent> components) {

    public ScanRequest {
        if (components == null || components.isEmpty()) {
            throw new IllegalArgumentException("At least one diagnostic component must be requested");
        }
        Set<DiagnosticComponent> seen = new HashSet<>();
        for (DiagnosticComponent component : components) {
            if (component == null) {
                throw new IllegalArgumentException("Diagnostic component must not be null");
            }
            if (!seen.add(component)) {
                throw new IllegalArgumentException("Duplicate diagnostic component requested: " + component);
            }
        }
        components = List.copyOf(components);
    }

    public static ScanRequest comprehensive() {
        return new ScanRequest(Arrays.asList(DiagnosticComponent.values()));
    }

    public boolean isComprehensive() {
        return components.size() == DiagnosticComponent.values().length;
    }
}

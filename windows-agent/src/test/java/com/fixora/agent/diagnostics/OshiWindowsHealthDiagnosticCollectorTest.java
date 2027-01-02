package com.fixora.agent.diagnostics;

import org.junit.jupiter.api.Test;
import oshi.SystemInfo;
import oshi.software.os.OperatingSystem;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OshiWindowsHealthDiagnosticCollectorTest {

    @Test
    void collectsWindowsHealthOnCurrentMachine() {
        OshiWindowsHealthDiagnosticCollector collector = new OshiWindowsHealthDiagnosticCollector();
        WindowsHealthMetrics metrics = collector.collectWindowsHealthMetrics();

        assertTrue(metrics.hasAnyMetric());
        assertNotNull(metrics.windowsVersion());
        assertFalse(metrics.windowsVersion().isBlank());
        assertNotNull(metrics.buildNumber());
        assertNotNull(metrics.systemUptimeSeconds());
        assertTrue(metrics.systemUptimeSeconds() >= 0);
        assertEquals(7, metrics.observationWindowDays());
        assertNull(metrics.pendingUpdatesCount());
    }

    @Test
    void parsesEventsWithDeduplicationAndDistinguishesZeroFromUnavailable() throws Exception {
        OperatingSystem os = new SystemInfo().getOperatingSystem();

        // Empty XML output => 0 events found (not null)
        OshiWindowsHealthDiagnosticCollector zeroCollector =
                new OshiWindowsHealthDiagnosticCollector(os, xpath -> "", 7);
        WindowsHealthMetrics zeroMetrics = zeroCollector.collectWindowsHealthMetrics();
        assertEquals(0, zeroMetrics.recentCriticalErrors());
        assertEquals(0, zeroMetrics.recentUnexpectedShutdowns());
        assertEquals(0, zeroMetrics.recentBsodEvents());

        // Event log failure => null counts (unavailable, not fabricated 0)
        OshiWindowsHealthDiagnosticCollector failingCollector =
                new OshiWindowsHealthDiagnosticCollector(os, xpath -> {
                    throw new IOException("Access denied");
                }, 7);
        WindowsHealthMetrics unavailableMetrics = failingCollector.collectWindowsHealthMetrics();
        assertNull(unavailableMetrics.recentCriticalErrors());
        assertNull(unavailableMetrics.recentUnexpectedShutdowns());
        assertNull(unavailableMetrics.recentBsodEvents());

        // Sample XML: Kernel-Power 41 + EventLog 6008 within same 2-minute window => 1 shutdown;
        // duplicate EventRecordID ignored; 1 BSOD 1001; 1 distinct Level=1 critical error
        String sampleXml = """
                <Event><System><Provider Name='Microsoft-Windows-Kernel-Power'/><EventID>41</EventID><Level>1</Level><TimeCreated SystemTime='2027-01-01T10:00:05.000Z'/><EventRecordID>101</EventRecordID></System></Event>
                <Event><System><Provider Name='EventLog'/><EventID>6008</EventID><Level>2</Level><TimeCreated SystemTime='2027-01-01T10:00:10.000Z'/><EventRecordID>102</EventRecordID></System></Event>
                <Event><System><Provider Name='EventLog'/><EventID>6008</EventID><Level>2</Level><TimeCreated SystemTime='2027-01-01T10:00:10.000Z'/><EventRecordID>102</EventRecordID></System></Event>
                <Event><System><Provider Name='Microsoft-Windows-WER-SystemErrorReporting'/><EventID>1001</EventID><Level>2</Level><TimeCreated SystemTime='2027-01-01T10:00:15.000Z'/><EventRecordID>103</EventRecordID></System></Event>
                <Event><System><Provider Name='CustomCriticalProvider'/><EventID>99</EventID><Level>1</Level><TimeCreated SystemTime='2027-01-01T11:00:00.000Z'/><EventRecordID>104</EventRecordID></System></Event>
                """;

        OshiWindowsHealthDiagnosticCollector.EventCounts counts =
                OshiWindowsHealthDiagnosticCollector.parseAndCountEvents(sampleXml);
        assertEquals(1, counts.unexpectedShutdowns());
        assertEquals(1, counts.bsodEvents());
        assertEquals(1, counts.criticalErrors());
    }
}

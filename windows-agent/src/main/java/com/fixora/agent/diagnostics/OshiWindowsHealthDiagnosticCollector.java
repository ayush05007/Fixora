package com.fixora.agent.diagnostics;

import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.platform.win32.WinReg;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import oshi.SystemInfo;
import oshi.software.os.OperatingSystem;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Collects read-only Windows Health metrics using OSHI and Windows {@code wevtutil}
 * over a 7-day observation window. Unavailable metrics are returned as {@code null}.
 */
public class OshiWindowsHealthDiagnosticCollector implements WindowsHealthDiagnosticCollector {

    public static final int DEFAULT_OBSERVATION_WINDOW_DAYS = 7;
    private static final long WEVTUTIL_TIMEOUT_SECONDS = 5L;

    @FunctionalInterface
    interface EventLogQueryRunner {
        String querySystemEventsXml(String xpathQuery) throws IOException;
    }

    private final OperatingSystem operatingSystem;
    private final EventLogQueryRunner eventLogQueryRunner;
    private final int observationWindowDays;

    public OshiWindowsHealthDiagnosticCollector() {
        this(
                new SystemInfo().getOperatingSystem(),
                OshiWindowsHealthDiagnosticCollector::runWevtutil,
                DEFAULT_OBSERVATION_WINDOW_DAYS
        );
    }

    OshiWindowsHealthDiagnosticCollector(
            OperatingSystem operatingSystem,
            EventLogQueryRunner eventLogQueryRunner,
            int observationWindowDays
    ) {
        this.operatingSystem = operatingSystem;
        this.eventLogQueryRunner = eventLogQueryRunner;
        this.observationWindowDays = observationWindowDays;
    }

    @Override
    public WindowsHealthMetrics collectWindowsHealthMetrics() {
        String windowsVersion = null;
        String buildNumber = null;
        if (operatingSystem != null && operatingSystem.getVersionInfo() != null) {
            String rawVersion = operatingSystem.getVersionInfo().getVersion();
            if (rawVersion != null && !rawVersion.isBlank()) {
                windowsVersion = rawVersion.trim();
            }
            String rawBuild = operatingSystem.getVersionInfo().getBuildNumber();
            if (rawBuild != null && !rawBuild.isBlank()) {
                buildNumber = rawBuild.trim();
            }
        }
        if (buildNumber == null) {
            buildNumber = readWindowsRegistryBuildNumber();
        }

        Long uptimeSeconds = null;
        if (operatingSystem != null) {
            long rawUptime = operatingSystem.getSystemUptime();
            if (rawUptime >= 0) {
                uptimeSeconds = rawUptime;
            }
        }

        long windowMs = Duration.ofDays(observationWindowDays).toMillis();
        EventCounts eventCounts = queryEventCounts(windowMs);

        // Pending Windows updates are not queried via network WUA scans to avoid
        // slow/offline failures or altering Windows Update state.
        return new WindowsHealthMetrics(
                windowsVersion,
                buildNumber,
                uptimeSeconds,
                observationWindowDays,
                eventCounts.criticalErrors(),
                eventCounts.unexpectedShutdowns(),
                eventCounts.bsodEvents(),
                null
        );
    }

    private EventCounts queryEventCounts(long windowMs) {
        String xpath = "*[System[TimeCreated[timediff(@SystemTime) <= " + windowMs + "] and "
                + "(Level=1 or EventID=6008 or EventID=1001)]]";
        String xmlOutput;
        try {
            xmlOutput = eventLogQueryRunner.querySystemEventsXml(xpath);
        } catch (IOException | RuntimeException ex) {
            return new EventCounts(null, null, null);
        }

        if (xmlOutput == null || xmlOutput.isBlank()) {
            return new EventCounts(0, 0, 0);
        }

        try {
            return parseAndCountEvents(xmlOutput);
        } catch (Exception ex) {
            return new EventCounts(null, null, null);
        }
    }

    static EventCounts parseAndCountEvents(String rawXmlFragments) throws Exception {
        String wrappedXml = "<Events>" + rawXmlFragments + "</Events>";

        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setExpandEntityReferences(false);

        DocumentBuilder builder = factory.newDocumentBuilder();
        Document doc = builder.parse(new InputSource(new StringReader(wrappedXml)));
        NodeList eventNodes = doc.getElementsByTagName("Event");

        Set<String> seenRecordIds = new HashSet<>();
        Set<Long> shutdownBootBuckets = new HashSet<>();
        int criticalErrors = 0;
        int unexpectedShutdowns = 0;
        int bsodEvents = 0;

        for (int i = 0; i < eventNodes.getLength(); i++) {
            Element eventEl = (Element) eventNodes.item(i);
            String recordId = childText(eventEl, "EventRecordID");
            if (recordId != null && !seenRecordIds.add(recordId)) {
                continue;
            }

            String eventIdText = childText(eventEl, "EventID");
            String levelText = childText(eventEl, "Level");
            String provider = providerName(eventEl);
            Instant created = timeCreated(eventEl);

            int eventId = parseIntOrDefault(eventIdText, -1);
            int level = parseIntOrDefault(levelText, -1);

            boolean isBsod = (eventId == 1001)
                    && ("Microsoft-Windows-WER-SystemErrorReporting".equalsIgnoreCase(provider)
                    || "BugCheck".equalsIgnoreCase(provider));
            boolean isUnexpectedShutdown = (eventId == 41 && "Microsoft-Windows-Kernel-Power".equalsIgnoreCase(provider))
                    || (eventId == 6008 && "EventLog".equalsIgnoreCase(provider));

            if (isBsod) {
                bsodEvents++;
            } else if (isUnexpectedShutdown) {
                // Deduplicate Kernel-Power 41 and EventLog 6008 from the same reboot within a 2-minute bucket.
                long bucket = (created != null) ? (created.getEpochSecond() / 120L) : i;
                if (shutdownBootBuckets.add(bucket)) {
                    unexpectedShutdowns++;
                }
            } else if (level == 1) {
                criticalErrors++;
            }
        }

        return new EventCounts(criticalErrors, unexpectedShutdowns, bsodEvents);
    }

    private static String runWevtutil(String xpathQuery) throws IOException {
        Process process = new ProcessBuilder(
                "wevtutil", "qe", "System", "/q:" + xpathQuery, "/f:xml"
        ).redirectErrorStream(false).start();

        try {
            byte[] stdoutBytes = process.getInputStream().readAllBytes();
            boolean finished = process.waitFor(WEVTUTIL_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new IOException("Timed out querying Windows System Event Log");
            }
            if (process.exitValue() != 0) {
                throw new IOException("wevtutil failed with exit code " + process.exitValue());
            }
            return new String(stdoutBytes, StandardCharsets.UTF_8);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted querying Windows System Event Log", ex);
        }
    }

    private static String childText(Element eventEl, String tagName) {
        NodeList nodes = eventEl.getElementsByTagName(tagName);
        if (nodes.getLength() == 0) {
            return null;
        }
        String text = nodes.item(0).getTextContent();
        return (text != null) ? text.trim() : null;
    }

    private static String providerName(Element eventEl) {
        NodeList nodes = eventEl.getElementsByTagName("Provider");
        if (nodes.getLength() == 0) {
            return null;
        }
        Element provider = (Element) nodes.item(0);
        return provider.getAttribute("Name");
    }

    private static Instant timeCreated(Element eventEl) {
        NodeList nodes = eventEl.getElementsByTagName("TimeCreated");
        if (nodes.getLength() == 0) {
            return null;
        }
        Element tc = (Element) nodes.item(0);
        String systemTime = tc.getAttribute("SystemTime");
        if (systemTime == null || systemTime.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(systemTime);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static int parseIntOrDefault(String text, int fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static String readWindowsRegistryBuildNumber() {
        try {
            String build = Advapi32Util.registryGetStringValue(
                    WinReg.HKEY_LOCAL_MACHINE,
                    "SOFTWARE\\Microsoft\\Windows NT\\CurrentVersion",
                    "CurrentBuildNumber"
            );
            return (build != null && !build.isBlank()) ? build.trim() : null;
        } catch (RuntimeException | LinkageError ex) {
            return null;
        }
    }

    record EventCounts(Integer criticalErrors, Integer unexpectedShutdowns, Integer bsodEvents) {
    }
}

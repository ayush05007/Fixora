package com.fixora.agent;

import com.fixora.agent.auth.AgentPairingToken;
import com.fixora.agent.auth.AgentPairingTokenReader;
import com.fixora.agent.client.AgentWebSocketClient;
import com.fixora.agent.config.AgentConfig;
import com.fixora.agent.diagnostics.BatteryScanRunner;
import com.fixora.agent.diagnostics.CpuScanRunner;
import com.fixora.agent.diagnostics.GpuScanRunner;
import com.fixora.agent.diagnostics.OshiBatteryDiagnosticCollector;
import com.fixora.agent.diagnostics.OshiCpuDiagnosticCollector;
import com.fixora.agent.diagnostics.OshiGpuDiagnosticCollector;
import com.fixora.agent.diagnostics.OshiRamDiagnosticCollector;
import com.fixora.agent.diagnostics.OshiStorageDiagnosticCollector;
import com.fixora.agent.diagnostics.OshiWindowsHealthDiagnosticCollector;
import com.fixora.agent.diagnostics.ParallelScanOrchestrator;
import com.fixora.agent.diagnostics.RamScanRunner;
import com.fixora.agent.diagnostics.StorageScanRunner;
import com.fixora.agent.diagnostics.WindowsHealthScanRunner;
import com.fixora.agent.protocol.AgentProtocolEncoder;
import com.fixora.agent.protocol.DiagnosticComponent;

import java.net.URI;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Entry point for the standalone Fixora Windows Diagnostic Agent.
 */
public final class FixoraWindowsAgentApplication {

    private FixoraWindowsAgentApplication() {
    }

    public static void main(String[] args) throws Exception {
        AgentConfig config = parseConfig(args);
        AgentPairingToken token = AgentPairingTokenReader.read(config.pairingTokenPath());
        OshiCpuDiagnosticCollector cpuCollector = new OshiCpuDiagnosticCollector();
        OshiRamDiagnosticCollector ramCollector = new OshiRamDiagnosticCollector();
        OshiGpuDiagnosticCollector gpuCollector = new OshiGpuDiagnosticCollector();
        OshiStorageDiagnosticCollector storageCollector = new OshiStorageDiagnosticCollector();
        OshiBatteryDiagnosticCollector batteryCollector = new OshiBatteryDiagnosticCollector();
        OshiWindowsHealthDiagnosticCollector windowsHealthCollector = new OshiWindowsHealthDiagnosticCollector();
        AgentProtocolEncoder encoder = new AgentProtocolEncoder();

        CountDownLatch shutdownLatch = new CountDownLatch(1);
        AtomicReference<AgentWebSocketClient> clientRef = new AtomicReference<>();

        CpuScanRunner cpuScanRunner = new CpuScanRunner(
                cpuCollector,
                encoder,
                json -> {
                    AgentWebSocketClient active = clientRef.get();
                    if (active != null) {
                        active.sendDiagnosticMessage(json);
                    }
                }
        );

        RamScanRunner ramScanRunner = new RamScanRunner(
                ramCollector,
                encoder,
                json -> {
                    AgentWebSocketClient active = clientRef.get();
                    if (active != null) {
                        active.sendDiagnosticMessage(json);
                    }
                }
        );

        GpuScanRunner gpuScanRunner = new GpuScanRunner(
                gpuCollector,
                encoder,
                json -> {
                    AgentWebSocketClient active = clientRef.get();
                    if (active != null) {
                        active.sendDiagnosticMessage(json);
                    }
                }
        );

        StorageScanRunner storageScanRunner = new StorageScanRunner(
                storageCollector,
                encoder,
                json -> {
                    AgentWebSocketClient active = clientRef.get();
                    if (active != null) {
                        active.sendDiagnosticMessage(json);
                    }
                }
        );

        BatteryScanRunner batteryScanRunner = new BatteryScanRunner(
                batteryCollector,
                encoder,
                json -> {
                    AgentWebSocketClient active = clientRef.get();
                    if (active != null) {
                        active.sendDiagnosticMessage(json);
                    }
                }
        );

        WindowsHealthScanRunner windowsHealthScanRunner = new WindowsHealthScanRunner(
                windowsHealthCollector,
                encoder,
                json -> {
                    AgentWebSocketClient active = clientRef.get();
                    if (active != null) {
                        active.sendDiagnosticMessage(json);
                    }
                }
        );

        try (ParallelScanOrchestrator orchestrator = new ParallelScanOrchestrator(Map.of(
                DiagnosticComponent.CPU, cpuScanRunner::handleStartScan,
                DiagnosticComponent.RAM, ramScanRunner::handleStartScan,
                DiagnosticComponent.GPU, gpuScanRunner::handleStartScan,
                DiagnosticComponent.STORAGE, storageScanRunner::handleStartScan,
                DiagnosticComponent.BATTERY, batteryScanRunner::handleStartScan,
                DiagnosticComponent.WINDOWS_HEALTH, windowsHealthScanRunner::handleStartScan
        ));
             AgentWebSocketClient client = new AgentWebSocketClient(
                     config,
                     token,
                     orchestrator
             )) {
            clientRef.set(client);
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                orchestrator.close();
                client.disconnect();
                shutdownLatch.countDown();
            }, "fixora-agent-shutdown"));

            String sessionId = client.connect().get();
            System.out.println("Fixora Windows Agent connected and authenticated (sessionId=" + sessionId + ").");
            shutdownLatch.await();
        }
    }

    public static AgentConfig parseConfig(String[] args) {
        URI backendUri = AgentConfig.DEFAULT_BACKEND_URI;
        Path tokenPath = null;

        if (args != null) {
            for (String arg : args) {
                if (arg == null) {
                    continue;
                }
                if (arg.startsWith("--backend-url=")) {
                    backendUri = URI.create(arg.substring("--backend-url=".length()));
                } else if (arg.startsWith("--token-path=")) {
                    tokenPath = Path.of(arg.substring("--token-path=".length()));
                }
            }
        }

        if (tokenPath == null) {
            tokenPath = AgentConfig.resolveDefaultTokenPath();
        }
        return new AgentConfig(backendUri, tokenPath, AgentConfig.DEFAULT_AUTH_TIMEOUT_MS);
    }
}

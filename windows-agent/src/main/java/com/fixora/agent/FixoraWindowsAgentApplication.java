package com.fixora.agent;

import com.fixora.agent.auth.AgentPairingToken;
import com.fixora.agent.auth.AgentPairingTokenReader;
import com.fixora.agent.client.AgentWebSocketClient;
import com.fixora.agent.config.AgentConfig;

import java.net.URI;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;

/**
 * Entry point for the standalone Fixora Windows Diagnostic Agent.
 * Connects to the local Spring Boot backend, authenticates, and waits for commands
 * without implementing automatic reconnection.
 */
public final class FixoraWindowsAgentApplication {

    private FixoraWindowsAgentApplication() {
    }

    public static void main(String[] args) throws Exception {
        AgentConfig config = parseConfig(args);
        AgentPairingToken token = AgentPairingTokenReader.read(config.pairingTokenPath());

        CountDownLatch shutdownLatch = new CountDownLatch(1);

        try (AgentWebSocketClient client = new AgentWebSocketClient(
                config,
                token,
                command -> System.out.println("Received START_SCAN for scanId=" + command.scanId()
                        + " categories=" + command.components().size()
                        + " (hardware diagnostics not implemented yet)")
        )) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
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

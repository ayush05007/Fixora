package com.fixora.backend.config;

import com.fixora.backend.FixoraBackendApplication;
import com.fixora.backend.service.ActiveScanTracker;
import com.fixora.backend.service.AgentConnectionService;
import com.fixora.backend.service.LocalFilePairingTokenStore;
import com.fixora.backend.service.PairingToken;
import com.fixora.backend.service.PairingTokenService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.WebApplicationType;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PairingTokenCliRunnerTest {

    @TempDir
    Path tempDir;

    @Test
    void doesNothingWithoutResetOption() {
        PairingTokenService service = new PairingTokenService(
                new LocalFilePairingTokenStore(tempDir.resolve("pairing.token")),
                new AgentConnectionService(new ActiveScanTracker())
        );
        PairingToken initial = service.getOrCreateToken();
        AtomicBoolean exited = new AtomicBoolean(false);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        PairingTokenCliRunner runner = new PairingTokenCliRunner(
                service,
                new PrintStream(buffer, true, StandardCharsets.UTF_8),
                () -> exited.set(true)
        );
        runner.run(new DefaultApplicationArguments());

        assertFalse(exited.get());
        assertEquals(initial, service.getOrCreateToken());
        assertEquals("", buffer.toString(StandardCharsets.UTF_8));
    }

    @Test
    void resetsTokenWithoutPrintingSecretValue() {
        PairingTokenService service = new PairingTokenService(
                new LocalFilePairingTokenStore(tempDir.resolve("pairing.token")),
                new AgentConnectionService(new ActiveScanTracker())
        );
        PairingToken initial = service.getOrCreateToken();
        AtomicBoolean exited = new AtomicBoolean(false);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        PairingTokenCliRunner runner = new PairingTokenCliRunner(
                service,
                new PrintStream(buffer, true, StandardCharsets.UTF_8),
                () -> exited.set(true)
        );
        runner.run(new DefaultApplicationArguments("--reset-pairing-token"));

        PairingToken updated = service.getOrCreateToken();
        String printed = buffer.toString(StandardCharsets.UTF_8);

        assertTrue(exited.get());
        assertNotEquals(initial, updated);
        assertFalse(printed.contains(initial.value()));
        assertFalse(printed.contains(updated.value()));
        assertTrue(printed.contains("reset"));
    }

    @Test
    void cliResetDisablesWebServerStartup() {
        assertEquals(
                WebApplicationType.NONE,
                FixoraBackendApplication.resolveWebApplicationType(new String[]{"--reset-pairing-token"})
        );
        assertEquals(
                WebApplicationType.SERVLET,
                FixoraBackendApplication.resolveWebApplicationType(new String[0])
        );
    }
}

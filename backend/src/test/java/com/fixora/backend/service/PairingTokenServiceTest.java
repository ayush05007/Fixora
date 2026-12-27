package com.fixora.backend.service;

import com.fixora.backend.dto.AgentConnectionState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PairingTokenServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void generatesTokenOnceAndPersistsAcrossServiceRestarts() {
        Path tokenPath = tempDir.resolve("Fixora").resolve("pairing.token");
        LocalFilePairingTokenStore store1 = new LocalFilePairingTokenStore(tokenPath);
        AgentConnectionService conn1 = new AgentConnectionService(new ActiveScanTracker());
        PairingTokenService service1 = new PairingTokenService(store1, conn1);

        service1.initialize();
        PairingToken firstToken = service1.getOrCreateToken();
        assertEquals(43, firstToken.value().length());
        assertEquals(firstToken, service1.getOrCreateToken());

        // Simulate application restart with fresh store and service instances
        LocalFilePairingTokenStore store2 = new LocalFilePairingTokenStore(tokenPath);
        AgentConnectionService conn2 = new AgentConnectionService(new ActiveScanTracker());
        PairingTokenService service2 = new PairingTokenService(store2, conn2);

        service2.initialize();
        PairingToken reloadedToken = service2.getOrCreateToken();
        assertEquals(firstToken, reloadedToken);
        assertTrue(service2.validate(firstToken.value()));
    }

    @Test
    void rejectsInvalidTokens() {
        LocalFilePairingTokenStore store = new LocalFilePairingTokenStore(tempDir.resolve("pairing.token"));
        PairingTokenService service = new PairingTokenService(store, new AgentConnectionService(new ActiveScanTracker()));
        PairingToken token = service.getOrCreateToken();

        assertFalse(service.validate(null));
        assertFalse(service.validate(""));
        assertFalse(service.validate("   "));
        assertFalse(service.validate("wrong-token"));
        assertFalse(service.validate(token.value().substring(0, 42) + (token.value().endsWith("A") ? "B" : "A")));
    }

    @Test
    void resetRegeneratesTokenInvalidatesOldTokenAndDisconnectsActiveAgent() {
        Path tokenPath = tempDir.resolve("Fixora").resolve("pairing.token");
        LocalFilePairingTokenStore store = new LocalFilePairingTokenStore(tokenPath);
        AgentConnectionService connectionService = new AgentConnectionService(new ActiveScanTracker());
        PairingTokenService service = new PairingTokenService(store, connectionService);

        PairingToken original = service.getOrCreateToken();
        connectionService.markConnected("agent-session-1");
        assertTrue(connectionService.isConnected());

        PairingToken regenerated = service.resetToken();

        assertNotEquals(original, regenerated);
        assertFalse(service.validate(original.value()));
        assertTrue(service.validate(regenerated.value()));
        assertEquals(AgentConnectionState.DISCONNECTED, connectionService.getStatus().state());

        // Persisted replacement survives restart
        PairingTokenService restarted = new PairingTokenService(
                new LocalFilePairingTokenStore(tokenPath),
                new AgentConnectionService(new ActiveScanTracker())
        );
        assertEquals(regenerated, restarted.getOrCreateToken());
    }

    @Test
    void doesNotSilentlyRegenerateMalformedTokenFile() throws IOException {
        Path tokenPath = tempDir.resolve("pairing.token");
        Files.writeString(tokenPath, "malformed-token", StandardCharsets.UTF_8);

        LocalFilePairingTokenStore store = new LocalFilePairingTokenStore(tokenPath);
        PairingTokenService service = new PairingTokenService(store, new AgentConnectionService(new ActiveScanTracker()));

        assertThrows(PairingTokenStorageException.class, service::initialize);
        assertEquals("malformed-token", Files.readString(tokenPath, StandardCharsets.UTF_8));
    }
}

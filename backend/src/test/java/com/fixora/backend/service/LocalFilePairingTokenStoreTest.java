package com.fixora.backend.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclFileAttributeView;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalFilePairingTokenStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void resolvesDefaultPathUnderLocalAppData() {
        Path resolved = LocalFilePairingTokenStore.resolveTokenPath("", "C:\\Users\\Test\\AppData\\Local");

        assertEquals(
                Path.of("C:\\Users\\Test\\AppData\\Local", "Fixora", "pairing.token").toAbsolutePath().normalize(),
                resolved
        );
    }

    @Test
    void failsSafelyWhenLocalAppDataIsMissingAndNoCustomPathConfigured() {
        assertThrows(
                PairingTokenStorageException.class,
                () -> LocalFilePairingTokenStore.resolveTokenPath("", null)
        );
        assertThrows(
                PairingTokenStorageException.class,
                () -> LocalFilePairingTokenStore.resolveTokenPath("   ", "   ")
        );
    }

    @Test
    void loadReturnsEmptyWhenFileIsMissing() {
        LocalFilePairingTokenStore store = new LocalFilePairingTokenStore(tempDir.resolve("Fixora").resolve("pairing.token"));

        assertEquals(Optional.empty(), store.load());
    }

    @Test
    void saveNewStoresTokenWithRestrictivePermissionsAndRefusesOverwrite() throws IOException {
        Path fixoraDir = tempDir.resolve("Fixora");
        Path tokenFile = fixoraDir.resolve("pairing.token");
        LocalFilePairingTokenStore store = new LocalFilePairingTokenStore(tokenFile);
        PairingToken token = randomToken();

        store.saveNew(token);

        assertTrue(Files.exists(tokenFile));
        assertEquals(Optional.of(token), store.load());

        assertStrictOwnerAndSystemAcl(fixoraDir);
        assertStrictOwnerAndSystemAcl(tokenFile);

        assertThrows(PairingTokenStorageException.class, () -> store.saveNew(randomToken()));
        assertEquals(Optional.of(token), store.load());
    }

    @Test
    void loadTightensPermissionsOnExistingTokenFileWithoutOverwritingToken() throws IOException {
        Path fixoraDir = tempDir.resolve("Fixora");
        Files.createDirectories(fixoraDir);
        Path tokenFile = fixoraDir.resolve("pairing.token");
        PairingToken existing = randomToken();
        Files.writeString(tokenFile, existing.value() + System.lineSeparator(), StandardCharsets.UTF_8);

        LocalFilePairingTokenStore store = new LocalFilePairingTokenStore(tokenFile);
        Optional<PairingToken> loaded = store.load();

        assertEquals(Optional.of(existing), loaded);
        assertStrictOwnerAndSystemAcl(fixoraDir);
        assertStrictOwnerAndSystemAcl(tokenFile);
    }

    private void assertStrictOwnerAndSystemAcl(Path path) throws IOException {
        AclFileAttributeView aclView = Files.getFileAttributeView(path, AclFileAttributeView.class);
        if (aclView != null) {
            List<AclEntry> acl = aclView.getAcl();
            String ownerName = aclView.getOwner().getName();
            assertFalse(acl.isEmpty());
            assertTrue(acl.size() <= 2, "Expected no inherited principals, but ACL had " + acl.size() + " entries");
            boolean hasOwner = false;
            for (AclEntry entry : acl) {
                String principal = entry.principal().getName();
                if (principal.equals(ownerName)) {
                    hasOwner = true;
                }
                assertTrue(
                        principal.equals(ownerName) || principal.endsWith("\\SYSTEM") || principal.equals("SYSTEM"),
                        "Unexpected principal in ACL: " + principal
                );
            }
            assertTrue(hasOwner, "Owner must be present in ACL");
        }
    }

    @Test
    void replaceAtomicallyOverwritesExistingToken() {
        Path tokenFile = tempDir.resolve("Fixora").resolve("pairing.token");
        LocalFilePairingTokenStore store = new LocalFilePairingTokenStore(tokenFile);
        PairingToken initial = randomToken();
        PairingToken replacement = randomToken();

        store.saveNew(initial);
        store.replace(replacement);

        assertEquals(Optional.of(replacement), store.load());
    }

    @Test
    void loadRejectsEmptyMalformedOrDirectoryFilesWithoutOverwritingOrLeakingContent() throws IOException {
        Path emptyFile = tempDir.resolve("empty.token");
        Files.writeString(emptyFile, "   ", StandardCharsets.UTF_8);
        LocalFilePairingTokenStore emptyStore = new LocalFilePairingTokenStore(emptyFile);
        assertThrows(PairingTokenStorageException.class, emptyStore::load);

        Path malformedFile = tempDir.resolve("malformed.token");
        String malformedContent = "corrupted-secret-value";
        Files.writeString(malformedFile, malformedContent, StandardCharsets.UTF_8);
        LocalFilePairingTokenStore malformedStore = new LocalFilePairingTokenStore(malformedFile);

        PairingTokenStorageException ex = assertThrows(PairingTokenStorageException.class, malformedStore::load);
        assertFalse(ex.getMessage().contains(malformedContent));
        assertEquals(malformedContent, Files.readString(malformedFile, StandardCharsets.UTF_8));

        Path dirPath = tempDir.resolve("token-dir");
        Files.createDirectories(dirPath);
        LocalFilePairingTokenStore dirStore = new LocalFilePairingTokenStore(dirPath);
        assertThrows(PairingTokenStorageException.class, dirStore::load);
    }

    @Test
    void saveNewFailsSafelyAndCleansTempFileWhenPermissionsCannotBeApplied() throws IOException {
        Path parentDir = tempDir.resolve("Fixora");
        Path tokenFile = parentDir.resolve("pairing.token");
        LocalFilePairingTokenStore failingStore = new LocalFilePairingTokenStore(tokenFile) {
            @Override
            protected void applyRestrictivePermissions(Path path) throws IOException {
                throw new IOException("Simulated ACL failure");
            }
        };

        assertThrows(PairingTokenStorageException.class, () -> failingStore.saveNew(randomToken()));
        assertFalse(Files.exists(tokenFile));
        if (Files.exists(parentDir)) {
            try (var stream = Files.list(parentDir)) {
                assertEquals(0, stream.count());
            }
        }
    }

    private PairingToken randomToken() {
        byte[] bytes = new byte[PairingToken.TOKEN_BYTE_LENGTH];
        new SecureRandom().nextBytes(bytes);
        return new PairingToken(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
    }
}

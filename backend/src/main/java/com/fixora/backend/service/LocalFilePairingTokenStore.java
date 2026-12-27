package com.fixora.backend.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.UserPrincipal;
import java.nio.file.attribute.UserPrincipalLookupService;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Stores the pairing token outside the repository at {@code %LOCALAPPDATA%\Fixora\pairing.token}
 * using restrictive owner/SYSTEM permissions and atomic file replacement.
 */
@Component
public class LocalFilePairingTokenStore implements PairingTokenStore {

    private static final String APP_DIR_NAME = "Fixora";
    private static final String TOKEN_FILE_NAME = "pairing.token";

    private final Path tokenPath;

    @Autowired
    public LocalFilePairingTokenStore(@Value("${fixora.agent.token-path:}") String configuredPath) {
        this(resolveTokenPath(configuredPath, System.getenv("LOCALAPPDATA")));
    }

    public LocalFilePairingTokenStore(Path tokenPath) {
        this.tokenPath = Objects.requireNonNull(tokenPath, "tokenPath must not be null").toAbsolutePath().normalize();
    }

    static Path resolveTokenPath(String configuredPath, String localAppData) {
        if (configuredPath != null && !configuredPath.isBlank()) {
            return Path.of(configuredPath).toAbsolutePath().normalize();
        }
        if (localAppData == null || localAppData.isBlank()) {
            throw new PairingTokenStorageException(
                    "LOCALAPPDATA environment variable is not set; cannot determine secure token location"
            );
        }
        return Path.of(localAppData, APP_DIR_NAME, TOKEN_FILE_NAME).toAbsolutePath().normalize();
    }

    public Path getTokenPath() {
        return tokenPath;
    }

    @Override
    public Optional<PairingToken> load() {
        if (Files.notExists(tokenPath)) {
            return Optional.empty();
        }
        if (Files.isDirectory(tokenPath)) {
            throw new PairingTokenStorageException("Pairing token path points to a directory");
        }

        String content;
        try {
            content = Files.readString(tokenPath, StandardCharsets.UTF_8).trim();
        } catch (IOException | SecurityException ex) {
            throw new PairingTokenStorageException("Unable to read pairing token file", ex);
        }

        if (content.isEmpty()) {
            throw new PairingTokenStorageException("Pairing token file is empty");
        }

        try {
            PairingToken token = new PairingToken(content);
            Path parentDir = tokenPath.getParent();
            if (parentDir != null) {
                applyRestrictivePermissions(parentDir);
            }
            applyRestrictivePermissions(tokenPath);
            return Optional.of(token);
        } catch (IllegalArgumentException ex) {
            throw new PairingTokenStorageException("Pairing token file is malformed", ex);
        } catch (IOException | SecurityException ex) {
            throw new PairingTokenStorageException("Unable to enforce restrictive permissions on existing pairing token", ex);
        }
    }

    @Override
    public void saveNew(PairingToken token) {
        Objects.requireNonNull(token, "token must not be null");
        if (Files.exists(tokenPath)) {
            throw new PairingTokenStorageException("Pairing token file already exists");
        }
        writeAtomically(token, false);
    }

    @Override
    public void replace(PairingToken token) {
        Objects.requireNonNull(token, "token must not be null");
        writeAtomically(token, true);
    }

    private void writeAtomically(PairingToken token, boolean replaceExisting) {
        Path parentDir = tokenPath.getParent();
        if (parentDir == null) {
            throw new PairingTokenStorageException("Pairing token path must have a parent directory");
        }

        try {
            Files.createDirectories(parentDir);
            applyRestrictivePermissions(parentDir);
        } catch (IOException | SecurityException ex) {
            throw new PairingTokenStorageException("Unable to prepare secure pairing token directory", ex);
        }

        Path tempFile = null;
        try {
            tempFile = Files.createTempFile(parentDir, "pairing-", ".tmp");
            applyRestrictivePermissions(tempFile);
            Files.writeString(tempFile, token.value() + System.lineSeparator(), StandardCharsets.UTF_8);

            if (replaceExisting) {
                moveReplacingAtomically(tempFile, tokenPath);
            } else {
                moveNewAtomically(tempFile, tokenPath);
            }
            applyRestrictivePermissions(tokenPath);
            tempFile = null;
        } catch (FileAlreadyExistsException ex) {
            throw new PairingTokenStorageException("Pairing token file already exists", ex);
        } catch (IOException | SecurityException ex) {
            throw new PairingTokenStorageException("Unable to store pairing token securely", ex);
        } finally {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                    // Best-effort cleanup of temporary file on failure.
                }
            }
        }
    }

    private void moveNewAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ex) {
            if (Files.exists(target)) {
                throw new FileAlreadyExistsException(target.toString());
            }
            Files.move(source, target);
        }
    }

    private void moveReplacingAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    protected void applyRestrictivePermissions(Path path) throws IOException {
        AclFileAttributeView aclView = Files.getFileAttributeView(path, AclFileAttributeView.class);
        if (aclView != null) {
            applyWindowsAcl(path, aclView);
            return;
        }

        PosixFileAttributeView posixView = Files.getFileAttributeView(path, PosixFileAttributeView.class);
        if (posixView != null) {
            Set<PosixFilePermission> permissions = Files.isDirectory(path)
                    ? EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE)
                    : EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);
            posixView.setPermissions(permissions);
            return;
        }

        throw new IOException("No supported secure file permission mechanism available");
    }

    private void applyWindowsAcl(Path path, AclFileAttributeView aclView) throws IOException {
        UserPrincipal owner = aclView.getOwner();
        if (owner == null) {
            owner = Files.getOwner(path);
        }
        Set<AclEntryPermission> fullControl = EnumSet.allOf(AclEntryPermission.class);
        List<AclEntry> entries = new ArrayList<>();
        entries.add(buildAllowEntry(owner, fullControl));

        UserPrincipal systemPrincipal = lookupSystemPrincipal(path.getFileSystem().getUserPrincipalLookupService());
        if (systemPrincipal != null && !systemPrincipal.equals(owner)) {
            entries.add(buildAllowEntry(systemPrincipal, fullControl));
        }

        aclView.setAcl(entries);
        stripInheritedWindowsAcl(path);
        verifyWindowsAcl(aclView, owner, systemPrincipal);
    }

    private void stripInheritedWindowsAcl(Path path) throws IOException {
        Process process = new ProcessBuilder(
                "icacls",
                path.toAbsolutePath().toString(),
                "/inheritance:r"
        ).redirectErrorStream(true).start();

        try {
            boolean finished = process.waitFor(5, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new IOException("Timed out while removing inherited Windows ACL entries");
            }
            if (process.exitValue() != 0) {
                throw new IOException("icacls failed with exit code " + process.exitValue());
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while removing inherited Windows ACL entries", ex);
        }
    }

    private void verifyWindowsAcl(
            AclFileAttributeView aclView,
            UserPrincipal owner,
            UserPrincipal systemPrincipal
    ) throws IOException {
        List<AclEntry> currentAcl = aclView.getAcl();
        if (currentAcl.isEmpty()) {
            throw new IOException("Windows ACL is empty after applying restrictive permissions");
        }
        for (AclEntry entry : currentAcl) {
            UserPrincipal principal = entry.principal();
            boolean isOwner = principal.equals(owner);
            boolean isSystem = systemPrincipal != null
                    ? principal.equals(systemPrincipal)
                    : (principal.getName().endsWith("\\SYSTEM") || principal.getName().equals("SYSTEM"));
            if (!isOwner && !isSystem) {
                throw new IOException("Unexpected principal retained in Windows ACL: " + principal.getName());
            }
        }
    }

    private AclEntry buildAllowEntry(UserPrincipal principal, Set<AclEntryPermission> permissions) {
        return AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(principal)
                .setPermissions(permissions)
                .build();
    }

    private UserPrincipal lookupSystemPrincipal(UserPrincipalLookupService lookupService) throws IOException {
        try {
            return lookupService.lookupPrincipalByName("NT AUTHORITY\\SYSTEM");
        } catch (IOException ex) {
            return lookupService.lookupPrincipalByName("SYSTEM");
        }
    }
}

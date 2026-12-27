package com.fixora.backend.service;

import java.util.Optional;

/**
 * Abstraction for persisting and loading the local Agent pairing token.
 * Allows future migration (for example, Windows DPAPI encryption) without changing callers.
 */
public interface PairingTokenStore {

    Optional<PairingToken> load();

    void saveNew(PairingToken token);

    void replace(PairingToken token);
}

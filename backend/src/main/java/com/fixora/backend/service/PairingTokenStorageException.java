package com.fixora.backend.service;

public class PairingTokenStorageException extends RuntimeException {

    public PairingTokenStorageException(String message) {
        super(message);
    }

    public PairingTokenStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}

package com.fixora.backend.service;

public class InvalidAgentMessageException extends RuntimeException {

    public InvalidAgentMessageException(String message) {
        super(message);
    }

    public InvalidAgentMessageException(String message, Throwable cause) {
        super(message, cause);
    }
}

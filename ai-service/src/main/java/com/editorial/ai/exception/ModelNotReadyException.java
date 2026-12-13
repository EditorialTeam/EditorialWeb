package com.editorial.ai.exception;

public class ModelNotReadyException extends RuntimeException {
    public ModelNotReadyException(String message) {
        super(message);
    }

    public ModelNotReadyException(String message, Throwable cause) {
        super(message, cause);
    }
}
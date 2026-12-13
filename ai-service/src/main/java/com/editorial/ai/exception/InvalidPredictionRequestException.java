package com.editorial.ai.exception;

public class InvalidPredictionRequestException extends RuntimeException {
    public InvalidPredictionRequestException(String message) {
        super(message);
    }
}
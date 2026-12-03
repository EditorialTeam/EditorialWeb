package com.editorial.auth.exception;

public class NotEnoughAttempsException extends RuntimeException {
    public NotEnoughAttempsException(String message) {
        super(message);
    }
    public NotEnoughAttempsException() {super();}
}

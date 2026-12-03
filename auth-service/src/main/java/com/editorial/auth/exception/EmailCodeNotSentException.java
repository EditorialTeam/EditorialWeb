package com.editorial.auth.exception;

public class EmailCodeNotSentException extends RuntimeException {
    public EmailCodeNotSentException(String message) {
        super(message);
    }
    public EmailCodeNotSentException() {super();}
}

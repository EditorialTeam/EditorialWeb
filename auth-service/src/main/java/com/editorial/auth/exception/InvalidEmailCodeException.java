package com.editorial.auth.exception;

public class InvalidEmailCodeException extends RuntimeException {
    public InvalidEmailCodeException(String message) {
        super(message);
    }
    public InvalidEmailCodeException() {super();}
}

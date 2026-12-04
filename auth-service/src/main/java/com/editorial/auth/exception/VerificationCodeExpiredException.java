package com.editorial.auth.exception;

public class VerificationCodeExpiredException extends RuntimeException {
    public VerificationCodeExpiredException(String message) {
        super(message);
    }
    public VerificationCodeExpiredException() {super();}
}

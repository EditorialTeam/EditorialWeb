package com.editorial.auth.exception;

public class AccountBannedException extends RuntimeException {
    public AccountBannedException(String message) {
        super(message);
    }
    public AccountBannedException() {super();}
}

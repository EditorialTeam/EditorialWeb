package com.editorial.auth.exception;

public class AccountTimedOutException extends RuntimeException {
    public AccountTimedOutException(String message) {
        super(message);
    }
    public AccountTimedOutException() {super();}
}

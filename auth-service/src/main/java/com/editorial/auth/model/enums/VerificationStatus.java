package com.editorial.auth.model.enums;

public enum VerificationStatus {
    CODE_DOES_NOT_MATCH,
    OUT_OF_ATTEMPTS,
    CODE_EXPIRED,
    SUCCESS,
    TIMEOUT
}

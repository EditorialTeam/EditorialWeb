package com.editorial.auth.dto.auth;

public record SendVerificationCodeRequest(String email,
                                          String emailCode) {
}

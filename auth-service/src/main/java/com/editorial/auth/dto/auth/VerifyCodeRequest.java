package com.editorial.auth.dto.auth;

public record VerifyCodeRequest(String email, String emailCode) {
}

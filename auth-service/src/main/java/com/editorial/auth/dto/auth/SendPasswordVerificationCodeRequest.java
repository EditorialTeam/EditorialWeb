package com.editorial.auth.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SendPasswordVerificationCodeRequest(@NotBlank @Email String email) {
}

package com.editorial.auth.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record VerifyPasswordRequest(
        @NotBlank @Email String email,
        @NotBlank @Size(max=6) String emailCode,
        @NotBlank @Size(min=6) String password) {
}

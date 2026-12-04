package com.editorial.auth.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record SendVerificationCodeRequest(@NotBlank @Email String email,
                                          @NotBlank String emailCode) {
}

package com.editorial.mail.dto;

import jakarta.validation.constraints.NotBlank;

public record SendEmailVerificationRequest(@NotBlank String email,
                                           @NotBlank String emailCode) {
}

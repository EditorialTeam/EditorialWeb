package com.editorial.auth.controller;

import com.editorial.auth.dto.auth.SendPasswordVerificationCodeRequest;
import com.editorial.auth.exception.GlobalExceptionHandler;
import com.editorial.auth.model.enums.VerificationStatus;
import com.editorial.auth.service.account.AccountService;
import com.editorial.auth.service.authentication.AuthService;
import com.editorial.auth.service.verification.EmailVerificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {
    private static final String EMAIL = "user@example.com";
    private static final String PASSWORD_REQUEST = """
            {"email":"user@example.com","emailCode":"012345","password":"new-password"}
            """;

    @Mock AuthService authService;
    @Mock AccountService accountService;
    @Mock EmailVerificationService verificationService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new AuthController(authService, accountService, verificationService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void shouldReadPasswordRecoveryEmailFromJson() throws Exception {
        mockMvc.perform(post("/api/auth/forgotten-password-send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\"}"))
                .andExpect(status().isNoContent());

        verify(verificationService).sendForgottenPasswordCode(new SendPasswordVerificationCodeRequest(EMAIL));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"email\":\"\"}", "{\"email\":\"invalid-email\"}"})
    void shouldRejectInvalidRecoveryEmail(String request) throws Exception {
        mockMvc.perform(post("/api/auth/forgotten-password-send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(verificationService);
    }

    @Test
    void shouldResetPasswordFromJson() throws Exception {
        when(verificationService.verifyPassword(EMAIL, "012345", "new-password")).thenReturn(VerificationStatus.SUCCESS);

        mockMvc.perform(post("/api/auth/verify-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PASSWORD_REQUEST))
                .andExpect(status().isNoContent());

        verify(verificationService).verifyPassword(EMAIL, "012345", "new-password");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"email\":\"invalid\",\"emailCode\":\"012345\",\"password\":\"new-password\"}",
            "{\"email\":\"user@example.com\",\"emailCode\":\"\",\"password\":\"new-password\"}",
            "{\"email\":\"user@example.com\",\"emailCode\":\"0123456\",\"password\":\"new-password\"}",
            "{\"email\":\"user@example.com\",\"emailCode\":\"012345\",\"password\":\"12345\"}"
    })
    void shouldRejectInvalidPasswordResetBody(String request) throws Exception {
        mockMvc.perform(post("/api/auth/verify-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(verificationService);
    }

    @ParameterizedTest
    @CsvSource({
            "CODE_DOES_NOT_MATCH, 400, INVALID_CODE",
            "CODE_EXPIRED, 403, CODE_EXPIRED",
            "OUT_OF_ATTEMPTS, 400, CODE_NOT_SENT",
            "TIMEOUT, 403, TIMED_OUT"
    })
    void shouldMapPasswordVerificationFailureToApiError(VerificationStatus result, int httpStatus, String code) throws Exception {
        when(verificationService.verifyPassword(EMAIL, "012345", "new-password")).thenReturn(result);

        mockMvc.perform(post("/api/auth/verify-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PASSWORD_REQUEST))
                .andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.code").value(code));
    }

    @ParameterizedTest
    @CsvSource({"/api/auth/resend, false", "/api/auth/resend-password-verification, true"})
    void shouldSelectCorrectResendMode(String path, boolean passwordChange) throws Exception {
        mockMvc.perform(post(path)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\"}"))
                .andExpect(status().isNoContent());

        verify(verificationService).resend(EMAIL, passwordChange);
    }
}

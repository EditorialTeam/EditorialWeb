package com.editorial.auth.service.authentication;

import com.editorial.auth.dto.auth.LoginRequest;
import com.editorial.auth.exception.AccountBannedException;
import com.editorial.auth.exception.AccountStillPendingException;
import com.editorial.auth.exception.InvalidCredentialsException;
import com.editorial.auth.model.entity.Account;
import com.editorial.auth.model.enums.AccountRole;
import com.editorial.auth.model.enums.AccountStatus;
import com.editorial.auth.repository.AccountRepository;
import com.editorial.auth.repository.EmailVerificationRepository;
import com.editorial.auth.repository.OutboxRepository;
import com.editorial.auth.service.token.JwtService;
import com.editorial.auth.service.token.RefreshTokenService;
import com.editorial.auth.service.verification.EmailVerificationService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringJUnitConfig(AuthTokenConfigurationTest.Config.class)
@TestPropertySource(properties = "app.jwt.access-token-expiration-seconds=73")
class AuthTokenConfigurationTest {
    @Configuration(proxyBeanMethods = false)
    @Import({AuthService.class, JwtService.class})
    static class Config {}

    @Autowired AuthService authService;
    @Autowired JwtService jwtService;
    @MockitoBean PasswordEncoder passwordEncoder;
    @MockitoBean AccountRepository repository;
    @MockitoBean EmailVerificationRepository emailVerificationRepository;
    @MockitoBean EmailVerificationService emailVerificationService;
    @MockitoBean RefreshTokenService tokenService;
    @MockitoBean OutboxRepository outboxRepository;
    @MockitoBean ObjectMapper objectMapper;
    @MockitoBean JwtEncoder jwtEncoder;
    @MockitoBean RSAPublicKey publicKey;

    @Test
    void shouldUseConfiguredTtlInLoginResponseAndJwtExpiration() {
        Account account = account(AccountStatus.ACTIVE);
        when(repository.findByEmail("user@example.com")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("password", "hash")).thenReturn(true);
        when(tokenService.generateRefreshToken(account)).thenReturn("refresh-token");
        stubEncodedJwt();

        var response = authService.login(new LoginRequest(" USER@EXAMPLE.COM ", "password"));

        assertEquals(73L, response.expiresIn());
        assertEquals("Bearer", response.tokenType());
        assertEquals("access-token", response.accessToken());
        assertEquals("refresh-token", response.refreshToken());
        ArgumentCaptor<JwtEncoderParameters> encoded = ArgumentCaptor.forClass(JwtEncoderParameters.class);
        verify(jwtEncoder).encode(encoded.capture());
        var claims = encoded.getValue().getClaims();
        assertEquals(Duration.ofSeconds(response.expiresIn()), Duration.between(claims.getIssuedAt(), claims.getExpiresAt()));
        assertEquals("7", claims.getSubject());
        assertEquals("USER", claims.getClaim("role"));
    }

    @Test
    void shouldUseConfiguredTtlWhenGeneratingAccessTokenDirectly() {
        stubEncodedJwt();

        assertEquals("access-token", jwtService.generateAccessToken(account(AccountStatus.ACTIVE)));

        ArgumentCaptor<JwtEncoderParameters> encoded = ArgumentCaptor.forClass(JwtEncoderParameters.class);
        verify(jwtEncoder).encode(encoded.capture());
        var claims = encoded.getValue().getClaims();
        assertEquals(Duration.ofSeconds(73), Duration.between(claims.getIssuedAt(), claims.getExpiresAt()));
    }

    @Test
    void shouldNotIssueTokensForBannedAccount() {
        when(repository.findByEmail("user@example.com")).thenReturn(Optional.of(account(AccountStatus.BANNED)));

        assertThrows(AccountBannedException.class,
                () -> authService.login(new LoginRequest("user@example.com", "password")));

        verifyNoInteractions(jwtEncoder, tokenService, passwordEncoder);
    }

    @Test
    void shouldNotIssueTokensForPendingAccount() {
        when(repository.findByEmail("user@example.com")).thenReturn(Optional.of(account(AccountStatus.PENDING)));

        assertThrows(AccountStillPendingException.class,
                () -> authService.login(new LoginRequest("user@example.com", "password")));

        verifyNoInteractions(jwtEncoder, tokenService, passwordEncoder);
    }

    @Test
    void shouldNotIssueTokensForIncorrectPassword() {
        when(repository.findByEmail("user@example.com")).thenReturn(Optional.of(account(AccountStatus.ACTIVE)));
        when(passwordEncoder.matches("wrong", "hash")).thenReturn(false);

        assertThrows(InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest("user@example.com", "wrong")));

        verifyNoInteractions(jwtEncoder, tokenService);
    }

    private Account account(AccountStatus status) {
        Account account = new Account("user", "user@example.com", "hash", AccountRole.USER, status);
        ReflectionTestUtils.setField(account, "id", 7L);
        return account;
    }

    private void stubEncodedJwt() {
        Jwt jwt = mock(Jwt.class);
        when(jwt.getTokenValue()).thenReturn("access-token");
        when(jwtEncoder.encode(any(JwtEncoderParameters.class))).thenReturn(jwt);
    }
}

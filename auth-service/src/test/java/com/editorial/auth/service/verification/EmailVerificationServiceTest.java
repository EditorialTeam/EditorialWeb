package com.editorial.auth.service.verification;

import com.editorial.auth.client.RestMailClient;
import com.editorial.auth.dto.auth.SendPasswordVerificationCodeRequest;
import com.editorial.auth.dto.auth.SendVerificationCodeRequest;
import com.editorial.auth.exception.AccountAlreadyExistsException;
import com.editorial.auth.exception.AccountNotFoundException;
import com.editorial.auth.exception.AccountTimedOutException;
import com.editorial.auth.model.entity.Account;
import com.editorial.auth.model.entity.EmailVerification;
import com.editorial.auth.model.entity.OutboxEvent;
import com.editorial.auth.model.enums.AccountRole;
import com.editorial.auth.model.enums.AccountStatus;
import com.editorial.auth.model.enums.VerificationStatus;
import com.editorial.auth.repository.AccountRepository;
import com.editorial.auth.repository.EmailVerificationRepository;
import com.editorial.auth.repository.OutboxRepository;
import com.editorial.auth.repository.RefreshTokenRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmailVerificationServiceTest {
    private static final String EMAIL = "user@example.com";

    @Mock EmailVerificationRepository repository;
    @Mock AccountRepository accountRepository;
    @Mock RestMailClient mailClient;
    @Mock PasswordEncoder passwordEncoder;
    @Mock OutboxRepository outboxRepository;
    @Mock RefreshTokenRepository refreshTokenRepository;
    @Mock ObjectMapper objectMapper;
    @InjectMocks EmailVerificationService service;

    @Test
    void shouldConfirmEmailAndRequestProfileCreation() {
        EmailVerification verification = findVerification();
        when(passwordEncoder.matches("012345", "hash")).thenReturn(true);

        assertEquals(VerificationStatus.SUCCESS, service.verifyEmail(EMAIL, "012345"));

        assertEquals(AccountStatus.PENDING, verification.getAccount().getStatus());
        verify(outboxRepository).save(any(OutboxEvent.class));
        verify(repository).delete(verification);
    }

    @Test
    void shouldCountWrongCodeWithoutConfirmingEmail() {
        EmailVerification verification = findVerification();

        assertEquals(VerificationStatus.CODE_DOES_NOT_MATCH, service.verifyEmail(EMAIL, "wrong"));

        assertEquals(1, verification.getAttempts());
        assertEquals(AccountStatus.AWAIT_VERIFICATION, verification.getAccount().getStatus());
        verifyNoInteractions(outboxRepository);
        verify(repository, never()).delete(any(EmailVerification.class));
    }

    @Test
    void shouldRejectExpiredCode() {
        EmailVerification verification = findVerification();
        verification.setExpiresAt(Instant.now().minusSeconds(60));
        when(passwordEncoder.matches("012345", "hash")).thenReturn(true);

        assertEquals(VerificationStatus.CODE_EXPIRED, service.verifyEmail(EMAIL, "012345"));

        assertEquals(AccountStatus.AWAIT_VERIFICATION, verification.getAccount().getStatus());
        verifyNoInteractions(outboxRepository);
    }

    @ParameterizedTest
    @CsvSource({"false, false", "false, true", "true, false", "true, true"})
    void shouldRejectResendDuringCooldownOrTimeout(boolean passwordChange, boolean blocked) {
        EmailVerification verification = findResendVerification(passwordChange);
        if (blocked) {
            verification.setTimeoutUntil(Instant.now().plusSeconds(600));
        } else {
            verification.setLastSentAt(Instant.now());
        }

        assertThrows(AccountTimedOutException.class, () -> service.resend(EMAIL, passwordChange));

        assertEquals("hash", verification.getCodeHash());
        verifyNoInteractions(mailClient);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldResendNewCodeAndRenewExpiration(boolean passwordChange) {
        EmailVerification verification = findResendVerification(passwordChange);
        verification.setExpiresAt(Instant.now().minusSeconds(60));
        verification.setAttempts(1);
        when(passwordEncoder.encode(anyString())).thenReturn("new-hash");
        Instant before = Instant.now();

        service.resend(EMAIL, passwordChange);

        ArgumentCaptor<SendVerificationCodeRequest> request = ArgumentCaptor.forClass(SendVerificationCodeRequest.class);
        verify(mailClient).sendCode(request.capture());
        assertEquals(EMAIL, request.getValue().email());
        assertTrue(request.getValue().emailCode().matches("[0-9]{6}"));
        verify(passwordEncoder).encode(request.getValue().emailCode());
        assertEquals("new-hash", verification.getCodeHash());
        assertEquals(1, verification.getAttempts());
        assertFalse(verification.getLastSentAt().isBefore(before));
        assertFalse(verification.getLastSentAt().isAfter(Instant.now()));
        assertEquals(Duration.ofSeconds(900), Duration.between(
                verification.getLastSentAt(), verification.getExpiresAt()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRejectResendForWrongAccountStatus(boolean passwordChange) {
        Account account = verification(passwordChange ? AccountStatus.AWAIT_VERIFICATION : AccountStatus.ACTIVE).getAccount();
        when(accountRepository.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(account));

        if (passwordChange) {
            assertThrows(AccessDeniedException.class, () -> service.resend(EMAIL, true));
        } else {
            assertThrows(AccountAlreadyExistsException.class, () -> service.resend(EMAIL, false));
        }

        verifyNoInteractions(repository, mailClient, passwordEncoder, refreshTokenRepository);
    }

    @Test
    void shouldCreateAndSendPasswordRecoveryCode() {
        Account account = verification(AccountStatus.ACTIVE).getAccount();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(passwordEncoder.encode(anyString())).thenReturn("recovery-hash");
        Instant before = Instant.now();

        service.sendForgottenPasswordCode(new SendPasswordVerificationCodeRequest(EMAIL));

        ArgumentCaptor<EmailVerification> saved = ArgumentCaptor.forClass(EmailVerification.class);
        ArgumentCaptor<SendVerificationCodeRequest> sent = ArgumentCaptor.forClass(SendVerificationCodeRequest.class);
        verify(repository).save(saved.capture());
        verify(mailClient).sendCode(sent.capture());
        EmailVerification verification = saved.getValue();
        assertSame(account, verification.getAccount());
        assertEquals("recovery-hash", verification.getCodeHash());
        assertEquals(0, verification.getAttempts());
        assertNull(verification.getTimeoutUntil());
        assertFalse(verification.getLastSentAt().isBefore(before));
        assertFalse(verification.getLastSentAt().isAfter(Instant.now()));
        assertEquals(Duration.ofMinutes(15), Duration.between(verification.getLastSentAt(), verification.getExpiresAt()));
        assertEquals(EMAIL, sent.getValue().email());
        assertTrue(sent.getValue().emailCode().matches("[0-9]{6}"));
        verify(passwordEncoder).encode(sent.getValue().emailCode());
        verifyNoInteractions(refreshTokenRepository, outboxRepository);
    }

    @Test
    void shouldRejectDuplicatePasswordRecoveryRequest() {
        Account account = verification(AccountStatus.ACTIVE).getAccount();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(repository.existsByAccountEmail(EMAIL)).thenReturn(true);

        assertThrows(AccessDeniedException.class,
                () -> service.sendForgottenPasswordCode(new SendPasswordVerificationCodeRequest(EMAIL)));

        verify(repository, never()).save(any(EmailVerification.class));
        verifyNoInteractions(mailClient, passwordEncoder);
    }

    @ParameterizedTest
    @EnumSource(value = AccountStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void shouldRejectPasswordRecoveryForNonActiveAccount(AccountStatus status) {
        Account account = verification(status).getAccount();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));

        assertThrows(AccessDeniedException.class,
                () -> service.sendForgottenPasswordCode(new SendPasswordVerificationCodeRequest(EMAIL)));

        verify(repository, never()).save(any(EmailVerification.class));
        verifyNoInteractions(mailClient, passwordEncoder);
    }

    @Test
    void shouldChangePasswordConsumeCodeAndDeleteRefreshTokens() {
        EmailVerification verification = findPasswordVerification();
        when(passwordEncoder.matches("012345", "hash")).thenReturn(true);
        when(passwordEncoder.encode("new-password")).thenReturn("new-password-hash");

        assertEquals(VerificationStatus.SUCCESS, service.verifyPassword(EMAIL, "012345", "new-password"));

        assertEquals("new-password-hash", verification.getAccount().getPasswordHash());
        assertEquals(AccountStatus.ACTIVE, verification.getAccount().getStatus());
        verify(repository).delete(verification);
        verify(refreshTokenRepository).deleteAllByAccountId(7L);
        verifyNoInteractions(mailClient, outboxRepository);
    }

    @Test
    void shouldCountWrongPasswordRecoveryCodeWithoutChangingPasswordOrSessions() {
        EmailVerification verification = findPasswordVerification();

        assertEquals(VerificationStatus.CODE_DOES_NOT_MATCH, service.verifyPassword(EMAIL, "wrong", "new-password"));

        assertEquals(1, verification.getAttempts());
        assertPasswordAndSessionsUnchanged(verification);
    }

    @Test
    void shouldRejectExpiredPasswordRecoveryCode() {
        EmailVerification verification = findPasswordVerification();
        verification.setExpiresAt(Instant.now().minusSeconds(60));
        when(passwordEncoder.matches("012345", "hash")).thenReturn(true);

        assertEquals(VerificationStatus.CODE_EXPIRED, service.verifyPassword(EMAIL, "012345", "new-password"));

        assertEquals(0, verification.getAttempts());
        assertPasswordAndSessionsUnchanged(verification);
    }

    @Test
    void shouldSetTimeoutAfterPasswordRecoveryAttemptsAreExhausted() {
        EmailVerification verification = findPasswordVerification();
        verification.setAttempts(2);
        Instant before = Instant.now();

        assertEquals(VerificationStatus.OUT_OF_ATTEMPTS, service.verifyPassword(EMAIL, "wrong", "new-password"));

        assertEquals(0, verification.getAttempts());
        assertFalse(verification.getTimeoutUntil().isBefore(before.plusSeconds(600)));
        assertFalse(verification.getTimeoutUntil().isAfter(Instant.now().plusSeconds(600)));
        assertPasswordAndSessionsUnchanged(verification);
    }

    @ParameterizedTest
    @EnumSource(value = AccountStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void shouldRejectPasswordChangeForNonActiveAccount(AccountStatus status) {
        Account account = verification(status).getAccount();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));

        assertThrows(AccessDeniedException.class, () -> service.verifyPassword(EMAIL, "012345", "new-password"));

        assertEquals("password-hash", account.getPasswordHash());
        verifyNoInteractions(repository, passwordEncoder, refreshTokenRepository);
    }

    @Test
    void shouldRejectPasswordChangeWhenRecoveryCodeIsMissing() {
        Account account = verification(AccountStatus.ACTIVE).getAccount();
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(repository.findByAccountEmail(EMAIL)).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class, () -> service.verifyPassword(EMAIL, "012345", "new-password"));

        assertEquals("password-hash", account.getPasswordHash());
        verifyNoInteractions(passwordEncoder, refreshTokenRepository);
    }

    private void assertPasswordAndSessionsUnchanged(EmailVerification verification) {
        assertEquals("password-hash", verification.getAccount().getPasswordHash());
        verify(passwordEncoder, never()).encode(anyString());
        verify(repository, never()).delete(any(EmailVerification.class));
        verifyNoInteractions(refreshTokenRepository, outboxRepository);
    }

    private EmailVerification findVerification() {
        return findResendVerification(false);
    }

    private EmailVerification findResendVerification(boolean passwordChange) {
        EmailVerification verification = verification(passwordChange ? AccountStatus.ACTIVE : AccountStatus.AWAIT_VERIFICATION);
        when(accountRepository.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(verification.getAccount()));
        when(repository.findByAccountEmail(EMAIL)).thenReturn(Optional.of(verification));
        return verification;
    }

    private EmailVerification findPasswordVerification() {
        EmailVerification verification = verification(AccountStatus.ACTIVE);
        when(accountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(verification.getAccount()));
        when(repository.findByAccountEmail(EMAIL)).thenReturn(Optional.of(verification));
        return verification;
    }

    private EmailVerification verification(AccountStatus status) {
        Account account = new Account("user", EMAIL, "password-hash", AccountRole.USER, status);
        ReflectionTestUtils.setField(account, "id", 7L);
        Instant now = Instant.now();
        return new EmailVerification(
                account, "User", "hash", now.plusSeconds(900), now.minusSeconds(120), 0);
    }
}

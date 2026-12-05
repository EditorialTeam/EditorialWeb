package com.editorial.auth.service.verification;

import com.editorial.auth.client.RestMailClient;
import com.editorial.auth.dto.auth.SendVerificationCodeRequest;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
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
    @ValueSource(booleans = {false, true})
    void shouldRejectResendDuringCooldownOrTimeout(boolean blocked) {
        EmailVerification verification = findVerification();
        if (blocked) {
            verification.setTimeoutUntil(Instant.now().plusSeconds(600));
        } else {
            verification.setLastSentAt(Instant.now());
        }

        assertThrows(AccountTimedOutException.class, () -> service.resend(EMAIL));

        assertEquals("hash", verification.getCodeHash());
        verifyNoInteractions(mailClient);
    }

    @Test
    void shouldResendNewCodeAndRenewExpiration() {
        EmailVerification verification = findVerification();
        verification.setExpiresAt(Instant.now().minusSeconds(60));
        when(passwordEncoder.encode(anyString())).thenReturn("new-hash");
        Instant before = Instant.now();

        service.resend(EMAIL);

        ArgumentCaptor<SendVerificationCodeRequest> request = ArgumentCaptor.forClass(SendVerificationCodeRequest.class);
        verify(mailClient).sendCode(request.capture());
        assertEquals(EMAIL, request.getValue().email());
        assertTrue(request.getValue().emailCode().matches("[0-9]{6}"));
        verify(passwordEncoder).encode(request.getValue().emailCode());
        assertEquals("new-hash", verification.getCodeHash());
        assertFalse(verification.getLastSentAt().isBefore(before));
        assertFalse(verification.getLastSentAt().isAfter(Instant.now()));
        assertEquals(Duration.ofSeconds(900), Duration.between(
                verification.getLastSentAt(), verification.getExpiresAt()));
    }

    private EmailVerification findVerification() {
        Account account = new Account("user", EMAIL, "password-hash", AccountRole.USER, AccountStatus.AWAIT_VERIFICATION);
        ReflectionTestUtils.setField(account, "id", 7L);
        Instant now = Instant.now();
        EmailVerification verification = new EmailVerification(
                account, "User", "hash", now.plusSeconds(900), now.minusSeconds(120), 0);
        when(accountRepository.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(account));
        when(repository.findByAccountEmail(EMAIL)).thenReturn(Optional.of(verification));
        return verification;
    }
}

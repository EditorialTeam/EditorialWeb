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
import com.editorial.auth.model.enums.AccountStatus;
import com.editorial.auth.model.enums.VerificationStatus;
import com.editorial.auth.producer.event.ProfileCreationRequested;
import com.editorial.auth.repository.AccountRepository;
import com.editorial.auth.repository.EmailVerificationRepository;
import com.editorial.auth.repository.OutboxRepository;
import com.editorial.auth.repository.RefreshTokenRepository;
import jakarta.validation.constraints.Email;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Service
public class EmailVerificationService {
    private final EmailVerificationRepository repository;
    private final AccountRepository accountRepository;
    private final RestMailClient mailClient;
    private final PasswordEncoder passwordEncoder;
    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;
    private final RefreshTokenRepository refreshTokenRepository;

    public EmailVerificationService(EmailVerificationRepository repository,
                                    RestMailClient mailClient,
                                    PasswordEncoder passwordEncoder,
                                    OutboxRepository outboxRepository,
                                    ObjectMapper objectMapper,
                                    AccountRepository accountRepository,
                                    RefreshTokenRepository refreshTokenRepository) {
        this.repository = repository;
        this.mailClient = mailClient;
        this.passwordEncoder = passwordEncoder;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
        this.accountRepository = accountRepository;
        this.refreshTokenRepository = refreshTokenRepository;
    }

    public String generateEmailCode() {
        return String.format(
                Locale.ROOT, "%06d", new SecureRandom().nextInt(1_000_000));
    }

    public VerificationStatus checkCode(String emailCode, EmailVerification verification, Instant now) {
        if (verification.getTimeoutUntil() != null && now.isBefore(verification.getTimeoutUntil())) {
            return VerificationStatus.TIMEOUT;
        }
        else if (passwordEncoder.matches(emailCode, verification.getCodeHash())
                && verification.getAttempts() != 2 && now.isBefore(verification.getExpiresAt())) {
            return VerificationStatus.SUCCESS;
        } else if (!passwordEncoder.matches(emailCode, verification.getCodeHash())
                && verification.getAttempts() < 2) {
            return VerificationStatus.CODE_DOES_NOT_MATCH;
        } else if (!now.isBefore(verification.getExpiresAt()) && verification.getAttempts() < 2) {
            return VerificationStatus.CODE_EXPIRED;
        }
        else {
            return VerificationStatus.OUT_OF_ATTEMPTS;
        }
    }

    @Transactional
    public VerificationStatus verifyPassword(String email, String emailCode, String password) {
        Account foundAccount = accountRepository.findByEmail(email).orElseThrow(AccountNotFoundException::new);
        if (foundAccount.getStatus() != AccountStatus.ACTIVE) throw new AccessDeniedException("Account is not registered yet");

        EmailVerification verification = repository.findByAccountEmail(email).orElseThrow(AccountNotFoundException::new);

        VerificationStatus verificationResult = checkCode(emailCode, verification, Instant.now());

        switch (verificationResult) {
            case SUCCESS -> {
                foundAccount.setPasswordHash(passwordEncoder.encode(password));
                repository.delete(verification);
                refreshTokenRepository.deleteAllByAccountId(foundAccount.getId());
            }

            case CODE_DOES_NOT_MATCH -> {
                verification.setAttempts(verification.getAttempts() + 1);
            }

            case CODE_EXPIRED, TIMEOUT -> {}

            case OUT_OF_ATTEMPTS -> {
                verification.setTimeoutUntil(Instant.now().plusSeconds(600));
                verification.setAttempts(0);
            }
        }

        return verificationResult;

    }

    @Transactional
    public void resend(String email, boolean isPasswordChange) {
        Account foundAccount = accountRepository.findByEmailForUpdate(email).orElseThrow(AccountNotFoundException::new);

        if (foundAccount.getStatus() != AccountStatus.AWAIT_VERIFICATION && !isPasswordChange) throw new AccountAlreadyExistsException("Already exists");
        if (foundAccount.getStatus() != AccountStatus.ACTIVE && isPasswordChange) throw new AccessDeniedException("Not enought rihgts");

        EmailVerification emailVerification = repository.findByAccountEmail(email).orElseThrow(AccountNotFoundException::new);

        Instant now = Instant.now();

        if ((emailVerification.getTimeoutUntil() != null && now.isBefore(emailVerification.getTimeoutUntil())) ||
                Duration.between(emailVerification.getLastSentAt(), now)
                        .compareTo(Duration.ofSeconds(60)) < 0) throw new AccountTimedOutException();

        String emailCode = generateEmailCode();

        emailVerification.setCodeHash(passwordEncoder.encode(emailCode));

        mailClient.sendCode(new SendVerificationCodeRequest(email, emailCode));

        emailVerification.setLastSentAt(now);
        emailVerification.setExpiresAt(now.plusSeconds(900));
    }

    @Transactional
    public void sendForgottenPasswordCode(SendPasswordVerificationCodeRequest request) {
        String email = request.email().toLowerCase(Locale.ROOT).strip();
        Account foundAccount = accountRepository.findByEmail(request.email()).orElseThrow(AccountNotFoundException::new);

        if (repository.existsByAccountEmail(email)) throw new AccessDeniedException("You've already sent the code");
        if (foundAccount.getStatus() != AccountStatus.ACTIVE) throw new AccessDeniedException("Account is not registered yet");

        String emailCode = generateEmailCode();

        Instant now = Instant.now();

        EmailVerification verification = new EmailVerification(
            foundAccount,
                "",
                passwordEncoder.encode(emailCode),
                now.plusSeconds(900),
                now,
                0
        );

        repository.save(verification);

        mailClient.sendCode(new SendVerificationCodeRequest(email, emailCode));
    }

    @Transactional
    public void sendCode(SendVerificationCodeRequest request) {
        EmailVerification emailVerification = repository.findByAccountEmail(request.email().toLowerCase(Locale.ROOT).strip()).orElseThrow(AccountNotFoundException::new);

        emailVerification.setLastSentAt(Instant.now());

        mailClient.sendCode(request);
    }

    @Transactional
    public VerificationStatus verifyEmail(String email, String emailCode) {
        Account foundAccount = accountRepository.findByEmailForUpdate(email).orElseThrow(AccountNotFoundException::new);

        if (foundAccount.getStatus() != AccountStatus.AWAIT_VERIFICATION) throw new AccountAlreadyExistsException("Already exists");

        EmailVerification verification = repository.findByAccountEmail(email).orElseThrow(AccountNotFoundException::new);

        VerificationStatus verificationResult = checkCode(emailCode, verification, Instant.now());

        switch (verificationResult) {
            case SUCCESS -> {
                Account saved = verification.getAccount();
                saved.setStatus(AccountStatus.PENDING);

                UUID uuid = UUID.randomUUID();
                ProfileCreationRequested registrationRequest = new ProfileCreationRequested(uuid, saved.getId(), saved.getUsername(), verification.getDisplayName());

                outboxRepository.save(new OutboxEvent(
                        uuid,
                        saved.getId(),
                        "PROFILE_CREATION_REQUESTED",
                        objectMapper.valueToTree(registrationRequest)
                ));

                repository.delete(verification);
            }

            case CODE_DOES_NOT_MATCH -> {
                verification.setAttempts(verification.getAttempts() + 1);
            }

            case CODE_EXPIRED, TIMEOUT -> {
                return verificationResult;
            }

            case OUT_OF_ATTEMPTS -> {
                verification.setTimeoutUntil(Instant.now().plusSeconds(600));
                verification.setAttempts(0);
            }
        }
        return verificationResult;
    }
}

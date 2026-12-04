package com.editorial.auth.service;

import com.editorial.auth.client.RestMailClient;
import com.editorial.auth.dto.auth.EmailVerificationStatusResponse;
import com.editorial.auth.dto.auth.SendVerificationCodeRequest;
import com.editorial.auth.exception.AccountNotFoundException;
import com.editorial.auth.exception.InvalidEmailCodeException;
import com.editorial.auth.exception.NotEnoughAttempsException;
import com.editorial.auth.exception.VerificationCodeExpiredException;
import com.editorial.auth.model.entity.Account;
import com.editorial.auth.model.entity.EmailVerification;
import com.editorial.auth.model.entity.OutboxEvent;
import com.editorial.auth.model.enums.AccountStatus;
import com.editorial.auth.producer.event.ProfileCreationRequested;
import com.editorial.auth.repository.EmailVerificationRepository;
import com.editorial.auth.repository.OutboxRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

@Service
public class EmailVerificationService {
    private final EmailVerificationRepository repository;
    private final AuthService authService;
    private final RestMailClient mailClient;
    private final PasswordEncoder passwordEncoder;
    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public EmailVerificationService(EmailVerificationRepository repository,
                                    AuthService authService,
                                    RestMailClient mailClient,
                                    PasswordEncoder passwordEncoder,
                                    OutboxRepository outboxRepository,
                                    ObjectMapper objectMapper) {
        this.authService = authService;
        this.repository = repository;
        this.mailClient = mailClient;
        this.passwordEncoder = passwordEncoder;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void sendCode(SendVerificationCodeRequest request) {
        EmailVerification emailVerification = repository.findByAccountEmail(request.email()).orElseThrow(AccountNotFoundException::new);

        emailVerification.setLastSentAt(Instant.now());

        mailClient.sendCode(request);
    }

    @Transactional
    public boolean verifyEmail(String email, String emailCode) {
        EmailVerification verification = repository.findByAccountEmail(email).orElseThrow(AccountNotFoundException::new);

        if (passwordEncoder.matches(emailCode, verification.getCodeHash())
                && verification.getAttempts() != 0 && Instant.now().isBefore(verification.getExpiresAt())) {
            Account saved = verification.getAccount();
            saved.setStatus(AccountStatus.PENDING);

            UUID uuid = UUID.randomUUID();
            ProfileCreationRequested registrationRequest = new ProfileCreationRequested(uuid, saved.getId(), saved.getUsername(), verification.getDisplayName());

            outboxRepository.save(new OutboxEvent(uuid, saved.getId(), "PROFILE_CREATION_REQUESTED", objectMapper.valueToTree(registrationRequest)));

            return true;
        } else if (!passwordEncoder.matches(emailCode, verification.getCodeHash())
                && verification.getAttempts() > 0) {
            verification.setAttempts(verification.getAttempts() - 1);
            return false;
        } else if (!Instant.now().isBefore(verification.getExpiresAt()) && verification.getAttempts() > 0) {
            throw new VerificationCodeExpiredException();
        } else {
            throw new NotEnoughAttempsException();
        }

    }
}

package com.editorial.auth.service.verification;

import com.editorial.auth.client.RestMailClient;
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

    public EmailVerificationService(EmailVerificationRepository repository,
                                    RestMailClient mailClient,
                                    PasswordEncoder passwordEncoder,
                                    OutboxRepository outboxRepository,
                                    ObjectMapper objectMapper,
                                    AccountRepository accountRepository) {
        this.repository = repository;
        this.mailClient = mailClient;
        this.passwordEncoder = passwordEncoder;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
        this.accountRepository = accountRepository;
    }

    public String generateEmailCode() {
        return String.format(
                Locale.ROOT, "%06d", new SecureRandom().nextInt(1_000_000));
    }

    @Transactional
    public void resend(String email) {
        Account foundAccount = accountRepository.findByEmailForUpdate(email).orElseThrow(AccountNotFoundException::new);

        if (foundAccount.getStatus() != AccountStatus.AWAIT_VERIFICATION) throw new AccountAlreadyExistsException("Already exists");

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
    public void sendCode(SendVerificationCodeRequest request) {
        EmailVerification emailVerification = repository.findByAccountEmail(request.email()).orElseThrow(AccountNotFoundException::new);

        emailVerification.setLastSentAt(Instant.now());

        mailClient.sendCode(request);
    }

    @Transactional
    public VerificationStatus verifyEmail(String email, String emailCode) {
        Account foundAccount = accountRepository.findByEmailForUpdate(email).orElseThrow(AccountNotFoundException::new);

        if (foundAccount.getStatus() != AccountStatus.AWAIT_VERIFICATION) throw new AccountAlreadyExistsException("Already exists");

        EmailVerification verification = repository.findByAccountEmail(email).orElseThrow(AccountNotFoundException::new);

        if (verification.getTimeoutUntil() != null && Instant.now().isBefore(verification.getTimeoutUntil())) throw new AccountTimedOutException();

        if (passwordEncoder.matches(emailCode, verification.getCodeHash())
                && verification.getAttempts() != 2 && Instant.now().isBefore(verification.getExpiresAt())) {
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
            return VerificationStatus.SUCCESS;
        } else if (!passwordEncoder.matches(emailCode, verification.getCodeHash())
                && verification.getAttempts() < 2) {
            verification.setAttempts(verification.getAttempts() + 1);
            return VerificationStatus.CODE_DOES_NOT_MATCH;
        } else if (!Instant.now().isBefore(verification.getExpiresAt()) && verification.getAttempts() < 2) {
            return VerificationStatus.CODE_EXPIRED;
        }
        else {
            verification.setTimeoutUntil(Instant.now().plusSeconds(600));
            verification.setAttempts(0);
            return VerificationStatus.OUT_OF_ATTEMPTS;
        }
    }

}

package com.editorial.auth.repository;

import com.editorial.auth.client.RestMailClient;
import com.editorial.auth.configuration.PasswordConfig;
import com.editorial.auth.exception.AccountNotFoundException;
import com.editorial.auth.model.entity.Account;
import com.editorial.auth.model.entity.EmailVerification;
import com.editorial.auth.model.entity.RefreshToken;
import com.editorial.auth.model.enums.AccountRole;
import com.editorial.auth.model.enums.AccountStatus;
import com.editorial.auth.model.enums.VerificationStatus;
import com.editorial.auth.service.account.AccountService;
import com.editorial.auth.service.verification.EmailVerificationService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Import({AccountService.class, EmailVerificationService.class, PasswordConfig.class})
public class AccountRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Autowired
    private AccountRepository repository;

    @Autowired
    private RefreshTokenRepository tokenRepository;

    @Autowired
    private EmailVerificationRepository emailVerificationRepository;

    @Autowired
    private AccountService accountService;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private EmailVerificationService emailVerificationService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private RestMailClient mailClient;

    @MockitoBean
    private ObjectMapper objectMapper;

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 3})
    void shouldPersistNewPasswordConsumeCodeAndRevokeOnlyOwnersTokens(int tokenCount) {
        Account account = repository.save(new Account("recover", "recover@example.com", passwordEncoder.encode("old-password"),
                AccountRole.USER, AccountStatus.ACTIVE));
        Account other = repository.save(new Account("other", "other@example.com", "other-hash",
                AccountRole.USER, AccountStatus.ACTIVE));
        Instant now = Instant.now();
        EmailVerification verification = emailVerificationRepository.save(new EmailVerification(
                account, "", passwordEncoder.encode("012345"), now.plusSeconds(900), now, 0));
        for (int i = 0; i < tokenCount; i++) {
            tokenRepository.save(new RefreshToken(account, "recovery-token-" + i, now, now.plusSeconds(3600), null));
        }
        RefreshToken otherToken = tokenRepository.save(new RefreshToken(other, "other-token", now, now.plusSeconds(3600), null));
        long accountId = account.getId();
        long verificationId = verification.getId();
        long otherTokenId = otherToken.getId();
        entityManager.flush();
        entityManager.clear();

        assertEquals(VerificationStatus.SUCCESS,
                emailVerificationService.verifyPassword("recover@example.com", "012345", "new-password"));
        entityManager.flush();
        entityManager.clear();

        Account updated = repository.findById(accountId).orElseThrow();
        assertTrue(passwordEncoder.matches("new-password", updated.getPasswordHash()));
        assertFalse(passwordEncoder.matches("old-password", updated.getPasswordHash()));
        assertEquals(AccountStatus.ACTIVE, updated.getStatus());
        assertEquals("recover", updated.getUsername());
        assertFalse(emailVerificationRepository.existsById(verificationId));
        var tokens = tokenRepository.findAll();
        assertEquals(1, tokens.size());
        assertEquals(otherTokenId, tokens.getFirst().getId());
        assertEquals("other-hash", repository.findById(other.getId()).orElseThrow().getPasswordHash());

        assertThrows(AccountNotFoundException.class,
                () -> emailVerificationService.verifyPassword("recover@example.com", "012345", "another-password"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 3})
    void shouldBanAccountAndDeleteOnlyItsRefreshTokens(int tokenCount) {
        Account account = repository.save(new Account("target", "target@example.com", "hash",
                AccountRole.USER, AccountStatus.ACTIVE));
        Account other = repository.save(new Account("other", "other@example.com", "hash",
                AccountRole.USER, AccountStatus.ACTIVE));
        Instant now = Instant.now();
        for (int i = 0; i < tokenCount; i++) {
            tokenRepository.save(new RefreshToken(account, "target-token-" + i, now, now.plusSeconds(3600), null));
        }
        RefreshToken otherToken = tokenRepository.save(new RefreshToken(other, "other-token", now, now.plusSeconds(3600), null));
        long accountId = account.getId();
        long otherId = other.getId();
        long otherTokenId = otherToken.getId();
        entityManager.flush();
        entityManager.clear();

        accountService.banAccount(accountId);
        entityManager.flush();
        entityManager.clear();

        assertEquals(AccountStatus.BANNED, repository.findById(accountId).orElseThrow().getStatus());
        assertEquals(AccountStatus.ACTIVE, repository.findById(otherId).orElseThrow().getStatus());
        var remainingTokens = tokenRepository.findAll();
        assertEquals(1, remainingTokens.size());
        assertEquals(otherTokenId, remainingTokens.getFirst().getId());
        assertEquals(otherId, remainingTokens.getFirst().getLinkedAccount().getId());
    }

    @Test
    void shouldSaveAndFindAccount() {
        Account account = new Account(
                "testuser",
                "test@example.com",
                "hashedpassword",
                AccountRole.USER,
                AccountStatus.ACTIVE
        );

        Account saved = repository.save(account);
        assertNotNull(saved.getId());

        Optional<Account> found = repository.findByEmail("test@example.com");
        assertTrue(found.isPresent());
        assertEquals("testuser", found.get().getUsername());
        assertEquals(AccountRole.USER, found.get().getRole());
        assertEquals(AccountStatus.ACTIVE, found.get().getStatus());

        assertTrue(repository.existsByUsername("testuser"));
        assertTrue(repository.existsByEmail("test@example.com"));
    }

    @Test
    void shouldCheckNonExistentAccount() {
        assertFalse(repository.existsByUsername("nonexistent"));
        assertFalse(repository.existsByEmail("nonexistent@example.com"));
        assertTrue(repository.findByEmail("nonexistent@example.com").isEmpty());
    }

    @ParameterizedTest
    @EnumSource(AccountStatus.class)
    void shouldCleanUpOnlyExpiredUnverifiedAccounts(AccountStatus status) {
        Instant now = Instant.now();
        Account old = repository.save(new Account("old", "old@example.com", "hash", AccountRole.USER, status));
        Account recent = repository.save(new Account("recent", "recent@example.com", "hash",
                AccountRole.USER, AccountStatus.AWAIT_VERIFICATION));
        EmailVerification oldVerification = emailVerificationRepository.save(new EmailVerification(
                old, "Old", "hash", now.minusSeconds(6300), now.minusSeconds(7200), 0));
        EmailVerification recentVerification = emailVerificationRepository.save(new EmailVerification(
                recent, "Recent", "hash", now.plusSeconds(600), now.minusSeconds(300), 0));
        RefreshToken token = tokenRepository.save(new RefreshToken(old, "old-token", now,
                now.plusSeconds(3600), null));
        entityManager.flush();
        entityManager.clear();

        accountService.cleanUpExpiredAccounts();
        entityManager.flush();
        entityManager.clear();

        boolean shouldRemain = status != AccountStatus.AWAIT_VERIFICATION;
        assertEquals(shouldRemain, repository.existsById(old.getId()));
        assertEquals(shouldRemain, emailVerificationRepository.existsById(oldVerification.getId()));
        assertEquals(shouldRemain, tokenRepository.existsById(token.getId()));
        assertTrue(repository.existsById(recent.getId()));
        assertTrue(emailVerificationRepository.existsById(recentVerification.getId()));
    }
}

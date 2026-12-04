package com.editorial.auth.service;

import com.editorial.auth.dto.account.EditAccountRequest;
import com.editorial.auth.dto.account.EditAccountResponse;
import com.editorial.auth.dto.account.GetAccountsResponse;
import com.editorial.auth.exception.AccountAlreadyExistsException;
import com.editorial.auth.exception.AccountNotFoundException;
import com.editorial.auth.exception.AccountStillPendingException;
import com.editorial.auth.exception.InvalidCredentialsException;
import com.editorial.auth.model.entity.Account;
import com.editorial.auth.model.entity.RefreshToken;
import com.editorial.auth.model.enums.AccountRole;
import com.editorial.auth.model.enums.AccountStatus;
import com.editorial.auth.repository.AccountRepository;
import com.editorial.auth.repository.EmailVerificationRepository;
import com.editorial.auth.repository.RefreshTokenRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class AccountService {
    private final AccountRepository repository;
    private final RefreshTokenRepository tokenRepository;
    private final EmailVerificationRepository emailVerificationRepository;
    public AccountService(AccountRepository repository,
                          RefreshTokenRepository tokenRepository,
                          EmailVerificationRepository emailVerificationRepository) {
        this.repository = repository;
        this.tokenRepository = tokenRepository;
        this.emailVerificationRepository = emailVerificationRepository;
    }

    @Transactional(readOnly = true)
    public Page<GetAccountsResponse> getAccounts(Pageable request) {
        return repository
                .findAll(request)
                .map((account) -> new GetAccountsResponse(
                        account.getId(),
                        account.getEmail(),
                        account.getUsername(),
                        account.getCreatedAt(),
                        account.getRole().name(),
                        account.getStatus().name()));

    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "accountById", key = "#accountId")
    public GetAccountsResponse getAccountById(Long accountId) {
        Account foundAccount = repository.findById(accountId).orElseThrow(AccountNotFoundException::new);
        return new GetAccountsResponse(
                foundAccount.getId(),
                foundAccount.getEmail(),
                foundAccount.getUsername(),
                foundAccount.getCreatedAt(),
                foundAccount.getRole().name(),
                foundAccount.getStatus().name());
    }

    @Transactional
    @CacheEvict(cacheNames = "accountById", key = "#accountId")
    public EditAccountResponse editAccount(Long accountId, EditAccountRequest request) {
        Account foundAccount = repository.findById(accountId).orElseThrow(AccountNotFoundException::new);

        String username = request.username();
        String email = request.email();
        String role = request.role();

        if (username != null && !foundAccount.getUsername().equals(username.toLowerCase(Locale.ROOT))) {
            username = username.toLowerCase(Locale.ROOT);
            if (repository.existsByUsername(username)) throw new AccountAlreadyExistsException("Account with this username already exists");
            foundAccount.setUsername(username);
        }

        if (email != null && !foundAccount.getEmail().equals(email.toLowerCase(Locale.ROOT))) {
            email = email.toLowerCase(Locale.ROOT);
            if (repository.existsByEmail(email)) throw new AccountAlreadyExistsException("Account already exists");
            foundAccount.setEmail(email);
        }

        if (role != null) foundAccount.setRole(AccountRole.valueOf(role));

        Account savedUser = repository.save(foundAccount);

        return new EditAccountResponse(savedUser.getEmail(), savedUser.getUsername(), savedUser.getRole().name());
    }

    @Transactional
    @CacheEvict(cacheNames = "accountById", key = "#accountId")
    public void banAccount(long accountId) {
        Account foundAccount = repository.findById(accountId).orElseThrow(AccountNotFoundException::new);

        if (foundAccount.getStatus().name().equals("PENDING")) throw new AccountStillPendingException();

        foundAccount.setStatus(AccountStatus.BANNED);
        tokenRepository.deleteAllByAccountId(accountId);
    }

    @Transactional
    @CacheEvict(cacheNames = "accountById", key = "#accountId")
    public void unbanAccount(long accountId) {
        Account foundAccount = repository.findById(accountId).orElseThrow(AccountNotFoundException::new);

        if (foundAccount.getStatus().name().equals("BANNED")) {
            foundAccount.setStatus(AccountStatus.ACTIVE);
        } else {
            throw new IllegalStateException();
        }
    }

    @CacheEvict(cacheNames = "accountById", allEntries = true)
    @Transactional
    public void cleanUpExpiredAccounts() {
        List<Account> expiredAccounts = emailVerificationRepository.findExpiredAccountsForUpdate(AccountStatus.AWAIT_VERIFICATION, Instant.now().minusSeconds(3600));
        Set<Long> accountIds = new HashSet<>();
        for (Account account : expiredAccounts) {
            accountIds.add(account.getId());
        }

        repository.deleteAllByIdInBatch(accountIds);
    }
}

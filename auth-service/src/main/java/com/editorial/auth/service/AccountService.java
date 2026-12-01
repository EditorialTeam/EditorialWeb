package com.editorial.auth.service;

import com.editorial.auth.dto.account.EditAccountRequest;
import com.editorial.auth.dto.account.EditAccountResponse;
import com.editorial.auth.dto.account.GetAccountsResponse;
import com.editorial.auth.exception.AccountNotFoundException;
import com.editorial.auth.model.entity.Account;
import com.editorial.auth.model.enums.AccountRole;
import com.editorial.auth.repository.AccountRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
    private final AccountRepository repository;

    public AccountService(AccountRepository repository) {
        this.repository = repository;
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
                        account.getRole().name()));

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
                foundAccount.getRole().name());
    }

    @Transactional
    @CacheEvict(cacheNames = "accountById", key = "#accountId")
    public EditAccountResponse editAccount(Long accountId, EditAccountRequest request) {
        Account foundAccount = repository.findById(accountId).orElseThrow(AccountNotFoundException::new);

        String username = request.username();
        String email = request.email();
        String role = request.role();

        if (username != null) foundAccount.setUsername(username);
        if (email != null) foundAccount.setEmail(email);
        if (role != null) foundAccount.setRole(AccountRole.valueOf(role));

        Account savedUser = repository.save(foundAccount);

        return new EditAccountResponse(savedUser.getEmail(), savedUser.getUsername(), savedUser.getRole().name());
    }
}

package com.editorial.auth.service.account;

import com.editorial.auth.dto.account.EditAccountRequest;
import com.editorial.auth.exception.*;
import com.editorial.auth.model.entity.Account;
import com.editorial.auth.model.enums.AccountRole;
import com.editorial.auth.model.enums.AccountStatus;
import com.editorial.auth.repository.AccountRepository;
import com.editorial.auth.repository.EmailVerificationRepository;
import com.editorial.auth.repository.RefreshTokenRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {
    @Mock AccountRepository repository;
    @Mock RefreshTokenRepository tokenRepository;
    @Mock EmailVerificationRepository emailVerificationRepository;
    @InjectMocks AccountService service;

    @Test
    void shouldNormalizeAndSaveUniqueFields() {
        Account account = findAccount(AccountStatus.ACTIVE);
        when(repository.save(account)).thenReturn(account);

        var response = service.editAccount(7L, new EditAccountRequest("NEW@EXAMPLE.COM", "NewName", "AUTHOR"));

        verify(repository).existsByUsername("newname");
        verify(repository).existsByEmail("new@example.com");
        verify(repository).save(account);
        assertEquals("newname", response.username());
        assertEquals("new@example.com", response.email());
        assertEquals("AUTHOR", response.role());
    }

    @ParameterizedTest
    @ValueSource(strings = {"taken", "TAKEN"})
    void shouldRejectDuplicateUsernameIgnoringCase(String username) {
        Account account = findAccount(AccountStatus.ACTIVE);
        when(repository.existsByUsername("taken")).thenReturn(true);

        assertThrows(AccountAlreadyExistsException.class,
                () -> service.editAccount(7L, new EditAccountRequest(null, username, null)));

        assertEquals("original", account.getUsername());
        verify(repository, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"taken@example.com", "TAKEN@EXAMPLE.COM"})
    void shouldRejectDuplicateEmailIgnoringCase(String email) {
        Account account = findAccount(AccountStatus.ACTIVE);
        when(repository.existsByEmail("taken@example.com")).thenReturn(true);

        assertThrows(AccountAlreadyExistsException.class,
                () -> service.editAccount(7L, new EditAccountRequest(email, null, null)));

        assertEquals("original@example.com", account.getEmail());
        verify(repository, never()).save(any());
    }

    @Test
    void shouldPreserveFieldsWhenOnlyRoleIsChanged() {
        Account account = findAccount(AccountStatus.ACTIVE);
        when(repository.save(account)).thenReturn(account);

        var response = service.editAccount(7L, new EditAccountRequest(null, null, "AUTHOR"));

        assertEquals("original", response.username());
        assertEquals("original@example.com", response.email());
        assertEquals("AUTHOR", response.role());
        verify(repository, never()).existsByUsername(anyString());
        verify(repository, never()).existsByEmail(anyString());
    }

    @ParameterizedTest
    @CsvSource({
            "original, original@example.com",
            "ORIGINAL, original@example.com",
            "original, ORIGINAL@EXAMPLE.COM",
            "ORIGINAL, ORIGINAL@EXAMPLE.COM"
    })
    void shouldAcceptOwnUsernameAndEmailWhenEditingAccount(String username, String email) {
        Account account = findAccount(AccountStatus.ACTIVE);
        when(repository.save(account)).thenReturn(account);

        var response = service.editAccount(7L, new EditAccountRequest(email, username, "AUTHOR"));

        assertEquals("original", response.username());
        assertEquals("original@example.com", response.email());
        assertEquals("AUTHOR", response.role());
        verify(repository).save(account);
        verify(repository, never()).existsByUsername(anyString());
        verify(repository, never()).existsByEmail(anyString());
    }

    @Test
    void shouldBanAccountAndRemoveAllRefreshTokens() {
        Account account = findAccount(AccountStatus.ACTIVE);

        service.banAccount(7L);

        assertEquals(AccountStatus.BANNED, account.getStatus());
        verify(tokenRepository).deleteAllByAccountId(7L);
        verifyNoMoreInteractions(tokenRepository);
    }

    @Test
    void shouldNotBanPendingAccount() {
        Account account = findAccount(AccountStatus.PENDING);

        assertThrows(AccountStillPendingException.class, () -> service.banAccount(7L));

        assertEquals(AccountStatus.PENDING, account.getStatus());
        verifyNoInteractions(tokenRepository);
    }

    @Test
    void shouldUnbanAccount() {
        Account account = findAccount(AccountStatus.BANNED);

        service.unbanAccount(7L);

        assertEquals(AccountStatus.ACTIVE, account.getStatus());
        verifyNoInteractions(tokenRepository);
    }

    @ParameterizedTest
    @EnumSource(value = AccountStatus.class, names = "BANNED", mode = EnumSource.Mode.EXCLUDE)
    void shouldRejectUnbanningAccountThatIsNotBanned(AccountStatus status) {
        Account account = findAccount(status);

        assertThrows(IllegalStateException.class, () -> service.unbanAccount(7L));

        assertEquals(status, account.getStatus());
        verifyNoInteractions(tokenRepository);
    }

    @Test
    void shouldIncludeStatusInAccountResponses() {
        Account active = new Account("alice", "alice@example.com", "hash", AccountRole.AUTHOR, AccountStatus.ACTIVE);
        Account banned = new Account("bob", "bob@example.com", "hash", AccountRole.USER, AccountStatus.BANNED);
        when(repository.findAll(PageRequest.of(0, 20))).thenReturn(new PageImpl<>(List.of(active, banned)));
        when(repository.findById(7L)).thenReturn(Optional.of(banned));

        var page = service.getAccounts(PageRequest.of(0, 20));
        var single = service.getAccountById(7L);

        assertEquals(2, page.getTotalElements());
        assertEquals("ACTIVE", page.getContent().get(0).status());
        assertEquals("BANNED", page.getContent().get(1).status());
        assertEquals("BANNED", single.status());
        assertEquals("USER", single.role());
    }

    @Test
    void shouldRejectOperationsOnMissingAccount() {
        when(repository.findById(7L)).thenReturn(Optional.empty());

        assertThrows(AccountNotFoundException.class, () -> service.banAccount(7L));
        assertThrows(AccountNotFoundException.class, () -> service.unbanAccount(7L));
        assertThrows(AccountNotFoundException.class,
                () -> service.editAccount(7L, new EditAccountRequest("new@example.com", "newname", null)));
        verifyNoInteractions(tokenRepository);
        verify(repository, never()).save(any());
    }

    private Account findAccount(AccountStatus status) {
        Account account = new Account("original", "original@example.com", "hash", AccountRole.USER, status);
        when(repository.findById(7L)).thenReturn(Optional.of(account));
        return account;
    }
}

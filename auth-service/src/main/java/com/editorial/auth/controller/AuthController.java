package com.editorial.auth.controller;

import com.editorial.auth.dto.account.GetAccountsResponse;
import com.editorial.auth.dto.auth.*;
import com.editorial.auth.dto.token.RefreshRequest;
import com.editorial.auth.dto.token.RefreshResponse;
import com.editorial.auth.producer.RegistrationEventProducer;
import com.editorial.auth.service.AccountService;
import com.editorial.auth.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.Objects;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService service;
    private final AccountService accountService;
    private final RegistrationEventProducer testKafka;
    public AuthController(AuthService service, AccountService accountService, RegistrationEventProducer testKafka) {
        this.service = service;
        this.accountService = accountService;
        this.testKafka = testKafka;
    }

    @GetMapping("/me")
    public ResponseEntity<AuthMeResponse> me(@AuthenticationPrincipal Jwt jwt) {
        long accountId = Long.parseLong(Objects.requireNonNull(jwt.getSubject()));
        GetAccountsResponse account = accountService.getAccountById(accountId);
        return ResponseEntity.ok(new AuthMeResponse(account.role(), account.status()));
    }

    @PostMapping("/register")
    public ResponseEntity<AccountRegisterResponse> register(@Valid @RequestBody RegisterAccountRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(service.login(request));
    }

    @PostMapping("/refresh")
    public ResponseEntity<RefreshResponse> refresh(@RequestBody RefreshRequest request) {
        return ResponseEntity.ok(service.refresh(request));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@RequestBody LogoutRequest request) {
        service.logout(request);
    }
}

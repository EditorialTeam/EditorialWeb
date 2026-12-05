package com.editorial.auth.controller;

import com.editorial.auth.dto.account.GetAccountsResponse;
import com.editorial.auth.dto.auth.*;
import com.editorial.auth.dto.token.RefreshRequest;
import com.editorial.auth.dto.token.RefreshResponse;
import com.editorial.auth.exception.AccountTimedOutException;
import com.editorial.auth.exception.InvalidEmailCodeException;
import com.editorial.auth.exception.NotEnoughAttempsException;
import com.editorial.auth.exception.VerificationCodeExpiredException;
import com.editorial.auth.model.enums.VerificationStatus;
import com.editorial.auth.service.account.AccountService;
import com.editorial.auth.service.authentication.AuthService;
import com.editorial.auth.service.verification.EmailVerificationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService service;
    private final AccountService accountService;
    private final EmailVerificationService emailVerificationService;

    public AuthController(AuthService service, AccountService accountService, EmailVerificationService emailVerificationService) {
        this.service = service;
        this.accountService = accountService;
        this.emailVerificationService = emailVerificationService;
    }

    @GetMapping("/me")
    public ResponseEntity<AuthMeResponse> me(@AuthenticationPrincipal Jwt jwt) {
        long accountId = Long.parseLong(Objects.requireNonNull(jwt.getSubject()));
        GetAccountsResponse account = accountService.getAccountById(accountId);
        return ResponseEntity.ok(new AuthMeResponse(account.role(), account.status()));
    }

    @PostMapping("/resend-password-verification")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resendPasswordEmail(@RequestBody ResendRequest request) {
        emailVerificationService.resend(request.email(), true);
    }

    @PostMapping("/verify-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyPassword(@Valid @RequestBody VerifyPasswordRequest request) {
        VerificationStatus decision = emailVerificationService.verifyPassword(request.email(), request.emailCode(), request.password());

        switch(decision) {
            case CODE_DOES_NOT_MATCH -> throw new InvalidEmailCodeException();
            case CODE_EXPIRED -> throw new VerificationCodeExpiredException();
            case OUT_OF_ATTEMPTS -> throw new NotEnoughAttempsException();
            case TIMEOUT -> throw new AccountTimedOutException();
        }
    }
    @PostMapping("/resend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resend(@RequestBody ResendRequest request) {
        emailVerificationService.resend(request.email(), false);
    }

    @PostMapping("/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verify(@RequestBody VerifyCodeRequest verifyCodeRequest) {
        VerificationStatus decision = emailVerificationService.verifyEmail(verifyCodeRequest.email(), verifyCodeRequest.emailCode());

        switch(decision) {
            case CODE_DOES_NOT_MATCH -> throw new InvalidEmailCodeException();
            case CODE_EXPIRED -> throw new VerificationCodeExpiredException();
            case OUT_OF_ATTEMPTS -> throw new NotEnoughAttempsException();
            case TIMEOUT -> throw new AccountTimedOutException();
        }
    }

    @PostMapping("/forgotten-password-send")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void sendForgottenPasswordCode(@RequestBody @Valid SendPasswordVerificationCodeRequest request) {
        emailVerificationService.sendForgottenPasswordCode(request);
    }


    @PostMapping("/register")
    @ResponseStatus(HttpStatus.OK)
    public void register(@Valid @RequestBody RegisterAccountRequest request) {
        AccountRegisterResponse response = service.register(request);
        emailVerificationService.sendCode(new SendVerificationCodeRequest(response.email(), response.emailCode()));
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

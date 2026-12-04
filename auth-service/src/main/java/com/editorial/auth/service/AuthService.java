package com.editorial.auth.service;

import com.editorial.auth.dto.auth.*;
import com.editorial.auth.dto.token.RefreshRequest;
import com.editorial.auth.dto.token.RefreshResponse;
import com.editorial.auth.dto.token.UpdateRefreshTokenTokenServiceResponse;
import com.editorial.auth.exception.*;
import com.editorial.auth.model.entity.Account;
import com.editorial.auth.model.entity.EmailVerification;
import com.editorial.auth.model.enums.AccountRole;
import com.editorial.auth.model.enums.AccountStatus;
import com.editorial.auth.model.entity.OutboxEvent;
import com.editorial.auth.producer.event.ProfileCreationRequested;
import com.editorial.auth.repository.AccountRepository;
import com.editorial.auth.repository.EmailVerificationRepository;
import com.editorial.auth.repository.OutboxRepository;
import jakarta.persistence.EntityManager;
import jakarta.validation.constraints.Email;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
@Slf4j
@Service
public class AuthService {
    private final PasswordEncoder passwordEncoder;
    private final AccountRepository repository;
    private final EmailVerificationRepository emailVerificationRepository;
    private final JwtService jwtService;
    private final RefreshTokenService tokenService;
    private final EmailVerificationService emailVerificationService;

    @Value("${app.jwt.access-token-expiration-seconds}")
    private String accessTokenTtl;

    public AuthService(
            PasswordEncoder passwordEncoder,
            AccountRepository repository,
            JwtService jwtService,
            RefreshTokenService tokenService,
            EmailVerificationRepository emailVerificationRepository,
            EmailVerificationService emailVerificationService
    ) {
        this.passwordEncoder = passwordEncoder;
        this.repository = repository;
        this.jwtService = jwtService;
        this.tokenService = tokenService;
        this.emailVerificationRepository = emailVerificationRepository;
        this.emailVerificationService = emailVerificationService;
    }

    @Transactional
    public AccountRegisterResponse register(RegisterAccountRequest request) {
        String email = request.email().strip().toLowerCase(Locale.ROOT);
        String username = request.username();

        Account saved = repository.findByEmailForUpdate(email).orElse(null);

        if (saved == null) {
            if (repository.existsByUsername(username)) {
                throw new AccountAlreadyExistsException("Username already exists");
            }

            saved = repository.save(new Account(
                    username,
                    email,
                    passwordEncoder.encode(request.password()),
                    AccountRole.USER,
                    AccountStatus.AWAIT_VERIFICATION));
        } else {
            if (saved.getStatus() != AccountStatus.AWAIT_VERIFICATION) {
                throw new AccountAlreadyExistsException("User already exists");
            }

            EmailVerification linkedEmailVerification = emailVerificationRepository.findByAccountEmail(email).get();

            if ((linkedEmailVerification.getTimeoutUntil() != null && Instant.now().isBefore(linkedEmailVerification.getTimeoutUntil())) || Duration.between(linkedEmailVerification.getLastSentAt(), Instant.now())
                    .compareTo(Duration.ofSeconds(1200)) < 0) throw new AccountTimedOutException();

            saved.setEmail(email);
            saved.setPasswordHash(passwordEncoder.encode(request.password()));
            saved.setUsername(username);

            emailVerificationRepository.delete(linkedEmailVerification);
            emailVerificationRepository.flush();
        }

        String emailCode = emailVerificationService.generateEmailCode();

        Instant now = Instant.now();

        emailVerificationRepository.save(new EmailVerification(
                saved,
                request.displayName(),
                passwordEncoder.encode(emailCode),
                now.plusSeconds(900),
                now,
                0));

        return new AccountRegisterResponse(
                saved.getUsername(),
                saved.getEmail(),
                emailCode,
                saved.getCreatedAt());
    }

    @Transactional
    public LoginResponse login(LoginRequest request) {
        String email = request.email().strip().toLowerCase(Locale.ROOT);
        String password = request.password();

        Account foundAccount = repository.findByEmail(email).orElseThrow(InvalidCredentialsException::new);

        if (foundAccount.getStatus() == AccountStatus.PENDING || foundAccount.getStatus() == AccountStatus.AWAIT_VERIFICATION) {
            throw new AccountStillPendingException();
        } else if (foundAccount.getStatus() == AccountStatus.BANNED) throw new AccountBannedException();

        if (passwordEncoder.matches(password, foundAccount.getPasswordHash())) {
            return new LoginResponse(tokenService.generateRefreshToken(foundAccount), jwtService.generateAccessToken(foundAccount),
                    "Bearer",
                    Long.parseLong(accessTokenTtl));
        } else {
            throw new InvalidCredentialsException();
        }
    }

    @Transactional
    public RefreshResponse refresh(RefreshRequest request) {
        UpdateRefreshTokenTokenServiceResponse tokenServiceUpdateToken = tokenService.updateRefreshToken(request.refreshToken());
        Account account = tokenServiceUpdateToken.account();
        if (account.getStatus() == AccountStatus.BANNED) {
            throw new AccountBannedException();
        }
        String refreshToken = tokenServiceUpdateToken.refreshToken();

        return new RefreshResponse(jwtService.generateAccessToken(account), refreshToken);
    }

    @Transactional
    public void logout(LogoutRequest request) {
        tokenService.removeRefreshToken(request.refreshToken());
    }
}

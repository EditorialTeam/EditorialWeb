package com.editorial.auth.service;

import com.editorial.auth.repository.EmailVerificationRepository;
import org.springframework.stereotype.Service;

@Service
public class EmailVerificationService {
    private final EmailVerificationRepository repository;
    private final AuthService authService;

    public EmailVerificationService(EmailVerificationRepository repository,
                                    AuthService authService) {
        this.authService = authService;
        this.repository = repository;
    }

    
}

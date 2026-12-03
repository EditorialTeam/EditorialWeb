package com.editorial.auth.repository;

import com.editorial.auth.model.entity.EmailVerification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface EmailVerificationRepository extends JpaRepository<EmailVerification, Long> {
    Optional<EmailVerification> findByAccountId(long accountId);
    Optional<EmailVerification> findByCodeHash(String codeHash);
    Optional<EmailVerification> findByAccountEmail(String email);
}

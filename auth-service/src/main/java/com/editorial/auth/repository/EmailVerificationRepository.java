package com.editorial.auth.repository;

import com.editorial.auth.model.entity.Account;
import com.editorial.auth.model.entity.EmailVerification;
import com.editorial.auth.model.enums.AccountStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmailVerificationRepository extends JpaRepository<EmailVerification, Long> {
    Optional<EmailVerification> findByAccountId(long accountId);
    Optional<EmailVerification> findByCodeHash(String codeHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<EmailVerification> findByAccountEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
    SELECT a
    FROM Account a
    WHERE a.status = :status
      AND EXISTS (
          SELECT ev.id
          FROM EmailVerification ev
          WHERE ev.account = a
            AND ev.lastSentAt < :threshold
      )
    """)
    List<Account> findExpiredAccountsForUpdate(
            AccountStatus status,
            Instant threshold
    );
}

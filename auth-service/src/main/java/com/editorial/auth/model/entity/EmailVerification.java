package com.editorial.auth.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name="email_verifications")
public class EmailVerification {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name="account_id", nullable = false, unique = true)
    private Account account;

    @Column(name="display_name", nullable = false)
    private String displayName;

    @Column(name="code_hash", nullable = false)
    private String codeHash;

    @Column(name="created_at", nullable = false)
    private Instant createdAt;

    @Column(name="expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name="last_sent_at")
    private Instant lastSentAt;

    @Column(name = "timeout_until")
    private Instant timeoutUntil;

    @Column(nullable = false)
    private int attempts;

    @PrePersist
    protected void onCreated() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    protected EmailVerification() {}

    public EmailVerification(Account account,
                             String displayName,
                             String codeHash,
                             Instant expiresAt,
                             Instant lastSentAt,
                             int attempts) {
        this.account = account;
        this.displayName = displayName;
        this.codeHash = codeHash;
        this.expiresAt = expiresAt;
        this.lastSentAt = lastSentAt;
        this.attempts = attempts;
    }

    public void setAccount(Account account) {
        this.account = account;
    }

    public void setAttempts(int attempts) {
        this.attempts = attempts;
    }

    public void setCodeHash(String codeHash) {
        this.codeHash = codeHash;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public void setLastSentAt(Instant lastSentAt) {
        this.lastSentAt = lastSentAt;
    }

    public void setTimeoutUntil(Instant timeoutUntil) {
        this.timeoutUntil = timeoutUntil;
    }

    public long getId() {
        return id;
    }

    public Account getAccount() {
        return account;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getCodeHash() {
        return codeHash;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Instant getLastSentAt() {
        return lastSentAt;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getTimeoutUntil() {
        return timeoutUntil;
    }
}

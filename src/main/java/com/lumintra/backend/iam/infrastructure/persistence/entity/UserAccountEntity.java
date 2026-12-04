package com.lumintra.backend.iam.infrastructure.persistence.entity;

import com.lumintra.backend.iam.domain.model.AccountStatus;
import com.lumintra.backend.iam.domain.model.AccountType;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.DynamicUpdate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Entity
@DynamicUpdate
@Table(name = "user_account")
@Getter
@Setter
public class UserAccountEntity {
    public boolean isAccessDisabled() {
        return status == AccountStatus.SUSPENDED || status == AccountStatus.DELETED;
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long accountId;

    @Column(unique = true, nullable = false)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false)
    private AccountType accountType;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "avatar_url")
    private String avatarUrl;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AccountStatus status;

    @Column(name = "created_at", updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts = 0;

    @Column(name = "lockout_until")
    private Instant lockoutUntil;

    /** Google "sub" claim of the linked Google account; null while not linked. */
    @Column(name = "google_subject", unique = true)
    private String googleSubject;

    /** True after the owner unlinked Google; blocks Google sign-in until they link again. Null means false. */
    @Column(name = "google_login_disabled")
    private Boolean googleLoginDisabled;

    public static UserAccountEntity createCustomerAccount(String email, String passwordHash) {
        UserAccountEntity account = new UserAccountEntity();
        account.setEmail(email);
        account.setPasswordHash(passwordHash);
        account.setAccountType(AccountType.CUSTOMER);
        account.setStatus(AccountStatus.PENDING_VERIFICATION);
        account.setCreatedAt(Instant.now());
        account.setFailedAttempts(0);
        return account;
    }

    public static UserAccountEntity createOAuthCustomerAccount(String email, String avatarUrl) {
        UserAccountEntity account = new UserAccountEntity();
        account.setEmail(email);
        account.setAccountType(AccountType.CUSTOMER);
        account.setStatus(AccountStatus.ACTIVE);
        account.setAvatarUrl(avatarUrl);
        account.setCreatedAt(Instant.now());
        account.setFailedAttempts(0);
        return account;
    }

    public static UserAccountEntity createInternalAccount(String email, String passwordHash) {
        UserAccountEntity account = new UserAccountEntity();
        account.email = email;
        account.passwordHash = passwordHash;
        account.accountType = AccountType.EMPLOYEE;
        account.status = AccountStatus.ACTIVE;
        return account;
    }

    public boolean isGoogleLoginTurnedOff() {
        return Boolean.TRUE.equals(googleLoginDisabled);
    }

    public boolean hasPassword() {
        return passwordHash != null && !passwordHash.isBlank();
    }

    // Linking and unlinking leave updatedAt alone: access and refresh tokens are bound to it, so touching it
    // would sign the owner out.
    public void linkGoogle(String subject) {
        this.googleSubject = subject;
        this.googleLoginDisabled = false;
    }

    public void unlinkGoogle() {
        this.googleSubject = null;
        this.googleLoginDisabled = true;
    }

    /**
     * Google proved ownership of an address that was registered but never verified. The unverified password is
     * dropped because someone else may have set it.
     */
    public void activateThroughVerifiedEmail() {
        this.passwordHash = null;
        this.status = AccountStatus.ACTIVE;
        // Changing updatedAt ends earlier sessions. Microseconds match the column, so the token issued in the same
        // request still matches after a reload.
        this.updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public void verifyEmail() {
        this.setStatus(AccountStatus.ACTIVE);
    }

    public void softDelete(Instant deletedAt) {
        this.status = AccountStatus.DELETED;
        this.updatedAt = deletedAt;
    }
}

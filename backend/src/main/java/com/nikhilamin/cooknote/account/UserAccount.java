package com.nikhilamin.cooknote.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/**
 * A CookNote account. Never serialized to the API:
 * responses use DTOs.
 */
@Entity
@Table(name = "user_account")
public class UserAccount {

    public static final String ROLE_USER = "USER";

    /** Administrators exist only through the local bootstrap. */
    public static final String ROLE_ADMIN = "ADMIN";

    /** Application-assigned, immutable, never reused. */
    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    /** As typed; uniqueness ignoring case comes from the lower(username) index. */
    @Column(name = "username", nullable = false, length = 30)
    private String username;

    /** {argon2}-prefixed Argon2id hash; never plain text. */
    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "role", nullable = false, length = 16, updatable = false)
    private String role;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Optimistic lock. Null until first persisted, so Spring Data sees a new entity. */
    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected UserAccount() {}

    private UserAccount(UUID id, String username, String passwordHash, String role, Instant createdAt) {
        this.id = id;
        this.username = username;
        this.passwordHash = passwordHash;
        this.role = role;
        this.createdAt = createdAt;
    }

    /** A new account from registration. The role is always USER. */
    public static UserAccount newUser(String username, String passwordHash, Instant createdAt) {
        return new UserAccount(UUID.randomUUID(), username, passwordHash, ROLE_USER, createdAt);
    }

    /** A new administrator, for the first-administrator bootstrap only. */
    public static UserAccount newAdmin(String username, String passwordHash, Instant createdAt) {
        return new UserAccount(UUID.randomUUID(), username, passwordHash, ROLE_ADMIN, createdAt);
    }

    public boolean isAdmin() {
        return ROLE_ADMIN.equals(role);
    }

    public UUID getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getRole() {
        return role;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Long getVersion() {
        return version;
    }

    public void rename(String newUsername) {
        this.username = newUsername;
    }

    public void changePasswordHash(String newPasswordHash) {
        this.passwordHash = newPasswordHash;
    }

    @Override
    public String toString() {
        // No username or hash: entities can end up in log messages.
        return "UserAccount[id=" + id + "]";
    }
}

package com.sabrinadecker.scheduling.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "owner_users")
public class OwnerUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Login username (e.g. "thayse"). Unique ignore-case via repository lookup.
     * Nullable in the schema so {@code ddl-auto: update} can add the column on existing volumes;
     * the seeder always fills it.
     */
    @Column(unique = true, length = 120)
    private String username;

    /**
     * Schema placeholder only — not used for login (username + password). Kept {@code NOT NULL
     * UNIQUE} for existing volumes; Hibernate {@code ddl-auto: update} does not drop that
     * constraint. Seed fills a synthetic {@code *@users.local} value.
     */
    @Column(nullable = false, unique = true, length = 180)
    private String email;

    /** Null until the owner sets a password via invite code (first access). */
    @Column
    private String passwordHash;

    /**
     * Nullable so Hibernate {@code ddl-auto: update} can add the column on volumes
     * that already have rows. Null means "not forced". See {@link #needsPasswordSetup()}.
     */
    @Column
    private Boolean mustChangePassword;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public boolean isMustChangePassword() {
        return Boolean.TRUE.equals(mustChangePassword);
    }

    public void setMustChangePassword(boolean mustChangePassword) {
        this.mustChangePassword = mustChangePassword;
    }

    public boolean needsPasswordSetup() {
        if (passwordHash == null || passwordHash.isBlank()) {
            return true;
        }
        return Boolean.TRUE.equals(mustChangePassword);
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

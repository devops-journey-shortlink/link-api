package com.shortlink.linkapi.link;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * A short link. Maps the table defined by Flyway V1; see IRD-001 section 3 for why each column
 * is shaped the way it is.
 *
 * <p>The id is assigned by the application rather than by the database, because a UUID needs no
 * sequence and being able to build the whole row before touching the database keeps the
 * collision retry in {@link LinkService} simple.
 */
@Entity
@Table(name = "link")
public class Link {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "code", nullable = false, updatable = false, length = 10)
    private String code;

    @Column(name = "original_url", nullable = false, columnDefinition = "text")
    private String originalUrl;

    @Column(name = "label", length = 50)
    private String label;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "expires_at")
    private Instant expiresAt;

    /**
     * SHA-256 hex of the manage token. The token itself is never stored, so a database dump
     * does not hand an attacker control of every link (IRD-001 section 3).
     */
    @Column(name = "manage_token_hash", nullable = false, length = 64)
    private String manageTokenHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Link() {
        // JPA
    }

    private Link(UUID id, String code, String originalUrl, String label, Instant expiresAt,
                 String manageTokenHash, Instant createdAt) {
        this.id = id;
        this.code = code;
        this.originalUrl = originalUrl;
        this.label = label;
        this.active = true;
        this.expiresAt = expiresAt;
        this.manageTokenHash = manageTokenHash;
        this.createdAt = createdAt;
    }

    /**
     * The only way to build a new link, so no caller can accidentally create one without a
     * token hash or with active set to false.
     */
    public static Link create(String code, String originalUrl, String label, Instant expiresAt,
                              String manageTokenHash) {
        return new Link(UUID.randomUUID(), code, originalUrl, label, expiresAt, manageTokenHash,
                Instant.now());
    }

    /** Soft delete. IRD-001 decision 7: a link row is never hard-deleted in normal operation. */
    public void disable() {
        this.active = false;
    }

    public boolean isExpiredAt(Instant now) {
        return expiresAt != null && expiresAt.isBefore(now);
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getOriginalUrl() {
        return originalUrl;
    }

    public String getLabel() {
        return label;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public String getManageTokenHash() {
        return manageTokenHash;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

package com.shortlink.linkapi.link;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * One recorded redirect. Append-only: IRD-001 decision 6 stores an event per click rather than
 * incrementing a counter, because per-day reporting is the reason the product exists and a
 * counter cannot be broken down after the fact.
 *
 * <p>link_id is mapped as a plain column rather than as a ManyToOne association. The foreign
 * key still exists in the database, which is what IRD-001 decision 8 requires; what is avoided
 * is loading a Link entity on the write path, which would turn one insert into a select plus an
 * insert on the busiest statement in the system.
 */
@Entity
@Table(name = "click")
public class Click {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY) // BIGSERIAL
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Column(name = "link_id", nullable = false, updatable = false)
    private UUID linkId;

    @Column(name = "clicked_at", nullable = false, updatable = false)
    private Instant clickedAt;

    @Column(name = "user_agent", length = 512)
    private String userAgent;

    /** SHA-256 over the client IP plus the configured salt. The raw IP is never stored. */
    @Column(name = "ip_hash", length = 64)
    private String ipHash;

    protected Click() {
        // JPA
    }

    public Click(UUID linkId, Instant clickedAt, String userAgent, String ipHash) {
        this.linkId = linkId;
        this.clickedAt = clickedAt;
        this.userAgent = userAgent;
        this.ipHash = ipHash;
    }

    public Long getId() {
        return id;
    }

    public UUID getLinkId() {
        return linkId;
    }

    public Instant getClickedAt() {
        return clickedAt;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public String getIpHash() {
        return ipHash;
    }
}

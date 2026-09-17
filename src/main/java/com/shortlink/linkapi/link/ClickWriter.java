package com.shortlink.linkapi.link;

import java.time.Instant;
import java.util.UUID;

/**
 * The one database write on the analytics path, behind an interface for a single reason: the
 * most important test in Sprint 1 (T-13, DOP-001 AC-6) has to force this write to fail and then
 * assert that the redirect still returns 302. With the write inlined into the recorder there
 * would be no seam to fail, and the product's central design decision would go unverified.
 */
public interface ClickWriter {

    void write(UUID linkId, Instant clickedAt, String userAgent, String ipHash);
}

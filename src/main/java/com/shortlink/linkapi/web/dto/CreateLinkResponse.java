package com.shortlink.linkapi.web.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * 201 body of POST /links - IRD-001 section 4.
 *
 * <p>Carries the fully-formed shortUrl rather than just the code, so the base domain lives in
 * one place (APP_SHORT_DOMAIN) and cannot drift between the API and the UI. IRD-002 section 5
 * forbids link-web from assembling one.
 *
 * <p>manageToken appears here and nowhere else in the API. It is returned once, at creation,
 * and only its hash is stored - so this record is the only object in the system that ever holds
 * the clear-text value. Losing it means losing management of the link, which is the accepted
 * cost of shipping without accounts (DOP-001 Non-Goals).
 */
public record CreateLinkResponse(
        UUID id,
        String code,
        String shortUrl,
        String originalUrl,
        String label,
        Instant expiresAt,
        Instant createdAt,
        String manageToken) {}

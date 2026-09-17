package com.shortlink.linkapi.web.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * 200 body of GET /links/{id}.
 *
 * <p>Deliberately not the same record as the creation response: this one has no manageToken
 * field at all. Reusing CreateLinkResponse with a null token would put the caller one bug away
 * from echoing a credential back, and would make "the token is never returned again" a runtime
 * property instead of something the type system guarantees.
 */
public record LinkResponse(
        UUID id,
        String code,
        String shortUrl,
        String originalUrl,
        String label,
        boolean active,
        Instant expiresAt,
        Instant createdAt) {}

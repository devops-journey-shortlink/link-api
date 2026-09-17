package com.shortlink.linkapi.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Body of POST /links - IRD-001 section 4.
 *
 * <p>expiresAt is a String rather than an Instant so that the two failure modes stay
 * distinguishable. If Jackson parsed it, a malformed value would fail during deserialisation
 * and a past value during validation, and both would surface as 400 - but IRD-001 section 8
 * requires a past expiry to be 422 EXPIRES_IN_PAST, because the request was well formed and a
 * business rule refused it. Parsing it in LinkRequestValidator keeps that distinction.
 *
 * <p>The annotations here cover only the cheap shape checks. Everything that needs the
 * configured short domain, or that decides between 400 and 422, lives in the validator.
 */
public record CreateLinkRequest(

        @NotBlank(message = "is required")
        @Size(max = 2048, message = "must be at most 2048 characters")
        String originalUrl,

        @Size(max = 50, message = "must be at most 50 characters")
        String label,

        String expiresAt) {}

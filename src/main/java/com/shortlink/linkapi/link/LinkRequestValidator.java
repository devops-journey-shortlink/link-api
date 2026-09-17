package com.shortlink.linkapi.link;

import com.shortlink.linkapi.config.AppProperties;
import com.shortlink.linkapi.error.ApiException;
import com.shortlink.linkapi.error.ErrorCode;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * The validation rules in IRD-001 section 8 that cannot be expressed as a bean-validation
 * annotation, kept in one class so each rule has exactly one home and can be unit-tested
 * without an HTTP request or a database.
 *
 * <p>The split between 400 and 422 is the point of this class. 400 VALIDATION_FAILED means the
 * request was the wrong shape - not a URL, too long, not a date. 422 EXPIRES_IN_PAST means the
 * shape was right and a business rule refused it. Collapsing the two would tell a caller to fix
 * their parser when the real problem was their calendar.
 */
@Component
public class LinkRequestValidator {

    private static final int MAX_URL_LENGTH = 2048;
    private static final int MAX_LABEL_LENGTH = 50;

    private final String shortDomainHost;
    private final int shortDomainPort;

    public LinkRequestValidator(AppProperties properties) {
        URI shortDomain = URI.create(properties.shortDomain());
        this.shortDomainHost = shortDomain.getHost();
        this.shortDomainPort = effectivePort(shortDomain);
    }

    /**
     * Returns the URL unchanged when every rule holds, so callers cannot forget to use the
     * validated value.
     */
    public String validateOriginalUrl(String originalUrl) {
        if (originalUrl == null || originalUrl.isBlank()) {
            throw ApiException.validation("originalUrl is required");
        }
        if (originalUrl.length() > MAX_URL_LENGTH) {
            throw ApiException.validation("originalUrl must be at most " + MAX_URL_LENGTH + " characters");
        }

        URI uri;
        try {
            uri = new URI(originalUrl);
        } catch (URISyntaxException e) {
            throw ApiException.validation("originalUrl is not a valid URL");
        }

        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            // Without this check, javascript: and data: URLs would be stored and then handed
            // back in a Location header, turning the redirect into a script-execution primitive
            // on every channel the seller posts to.
            throw ApiException.validation("originalUrl must use http or https");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw ApiException.validation("originalUrl must contain a host");
        }

        // Self-reference check. A code pointing at this service produces a redirect loop that
        // the browser breaks after a few hops, and each hop writes a click row - so the loop is
        // both a broken link and a write amplifier on the hot path.
        if (uri.getHost().equalsIgnoreCase(shortDomainHost) && effectivePort(uri) == shortDomainPort) {
            throw ApiException.validation("originalUrl must not point at the shortener itself");
        }

        return originalUrl;
    }

    public String validateLabel(String label) {
        if (label == null) {
            return null;
        }
        String trimmed = label.trim();
        if (trimmed.isEmpty()) {
            // An empty label and no label mean the same thing to a report, so they are stored
            // the same way rather than producing a nameless bucket in the statistics.
            return null;
        }
        if (trimmed.length() > MAX_LABEL_LENGTH) {
            throw ApiException.validation("label must be at most " + MAX_LABEL_LENGTH + " characters");
        }
        return trimmed;
    }

    /**
     * Parses the optional expiry. Unparseable is 400, in the past is 422 - the whole reason the
     * field arrives as a String rather than as an Instant is to keep those two outcomes apart.
     */
    public Instant validateExpiresAt(String expiresAt, Instant now) {
        if (expiresAt == null || expiresAt.isBlank()) {
            return null;
        }
        Instant parsed;
        try {
            parsed = OffsetDateTime.parse(expiresAt.trim()).toInstant();
        } catch (DateTimeParseException withOffset) {
            try {
                parsed = Instant.parse(expiresAt.trim());
            } catch (DateTimeParseException plainInstant) {
                throw ApiException.validation("expiresAt must be an ISO-8601 timestamp");
            }
        }
        if (!parsed.isAfter(now)) {
            throw new ApiException(ErrorCode.EXPIRES_IN_PAST);
        }
        return parsed;
    }

    /** Default ports are filled in, so http://example.com and http://example.com:80 compare equal. */
    private static int effectivePort(URI uri) {
        if (uri.getPort() != -1) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }
}

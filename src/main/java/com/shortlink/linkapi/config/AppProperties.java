package com.shortlink.linkapi.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.time.ZoneId;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Every setting from IRD-001 section 2, bound once at startup.
 *
 * <p>Binding them into one validated object rather than scattering {@code @Value} annotations
 * means a missing or nonsensical value fails the whole application context immediately, at
 * startup, with the offending key named — instead of failing on the first request that happens
 * to need it. IRD-003 section 7 requires configuration to arrive from the environment; this is
 * the single place that decides what "valid configuration" means.
 *
 * @param shortDomain        base used to build every {@code shortUrl}; the API is the only
 *                           component that knows it (IRD-002 section 5)
 * @param codeLength         generated code length, bounded by the {@code VARCHAR(10)} column
 * @param codeMaxRetries     collision retry budget before the caller gets 500
 * @param ipHashSalt         mixed into the SHA-256 of the client IP; rotating it makes stored
 *                           hashes uncorrelatable, which is the intended property
 * @param corsAllowedOrigins allow-list demanded by IRD-002 section 3; empty means no
 *                           cross-origin caller is permitted
 * @param reportTimezone     IANA zone that decides day boundaries in statistics
 * @param statsMaxRangeDays  upper bound on a stats range, so no query scans the whole table
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(

        @NotBlank String shortDomain,

        @Min(1) @Max(10) int codeLength,

        @Min(0) int codeMaxRetries,

        @NotBlank String ipHashSalt,

        List<String> corsAllowedOrigins,

        @NotBlank String reportTimezone,

        @Min(1) int statsMaxRangeDays,

        Click click,

        Retention retention) {

    /**
     * Parsed once rather than on every stats request. An invalid zone name is a configuration
     * error, so it must surface at startup, not on the first report a seller opens.
     */
    public ZoneId reportZone() {
        return ZoneId.of(reportTimezone);
    }

    /** Bounds for the click executor required by IRD-001 section 7. */
    public record Click(@Min(1) int threads, @Min(1) int queueCapacity, @Min(0) int shutdownGraceSeconds) {}

    /** The retention job described in IRD-003 section 9. */
    public record Retention(boolean enabled, @Min(1) int days, @NotBlank String cron,
                            @Min(1) int batchSize, long lockKey) {}
}

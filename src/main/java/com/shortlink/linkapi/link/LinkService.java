package com.shortlink.linkapi.link;

import com.shortlink.linkapi.config.AppProperties;
import com.shortlink.linkapi.error.ApiException;
import com.shortlink.linkapi.error.ErrorCode;
import com.shortlink.linkapi.web.dto.CreateLinkRequest;
import com.shortlink.linkapi.web.dto.CreateLinkResponse;
import com.shortlink.linkapi.web.dto.DailyClicks;
import com.shortlink.linkapi.web.dto.LinkResponse;
import com.shortlink.linkapi.web.dto.StatsResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every business rule in the system. IRD-001 makes this service the owner of both tables and of
 * all behaviour; the controllers above it only translate HTTP, and the repositories below it
 * only move rows.
 */
@Service
public class LinkService {

    private static final Logger log = LoggerFactory.getLogger(LinkService.class);

    /** IRD-001 section 4: a stats request with no range reports the last 30 days. */
    private static final int DEFAULT_RANGE_DAYS = 30;

    private final LinkRepository links;
    private final LinkInserter inserter;
    private final ClickStatsRepository clickStats;
    private final CodeGenerator codeGenerator;
    private final ManageTokens manageTokens;
    private final LinkRequestValidator validator;
    private final AppProperties properties;

    public LinkService(LinkRepository links, LinkInserter inserter, ClickStatsRepository clickStats,
                       CodeGenerator codeGenerator, ManageTokens manageTokens,
                       LinkRequestValidator validator, AppProperties properties) {
        this.links = links;
        this.inserter = inserter;
        this.clickStats = clickStats;
        this.codeGenerator = codeGenerator;
        this.manageTokens = manageTokens;
        this.validator = validator;
        this.properties = properties;
    }

    // ------------------------------------------------------------------ create

    /**
     * FR-1, FR-2, FR-8. Creates a link and returns the only response that ever carries the
     * clear-text manage token.
     *
     * <p>Not annotated Transactional on purpose. Each insert attempt needs its own transaction
     * so that a unique-constraint violation can be caught and retried; see {@link LinkInserter}.
     * An outer transaction here would be poisoned by the first collision and the retry would be
     * dead code.
     */
    public CreateLinkResponse create(CreateLinkRequest request) {
        Instant now = Instant.now();
        String originalUrl = validator.validateOriginalUrl(request.originalUrl());
        String label = validator.validateLabel(request.label());
        Instant expiresAt = validator.validateExpiresAt(request.expiresAt(), now);

        String token = manageTokens.newToken();
        String tokenHash = manageTokens.hash(token);

        // One attempt plus the configured retry budget. The caller never learns that a
        // collision happened: they did not choose the code and can do nothing about it
        // (IRD-001 section 5).
        int attempts = 1 + properties.codeMaxRetries();
        for (int attempt = 1; attempt <= attempts; attempt++) {
            Link candidate = Link.create(codeGenerator.generate(), originalUrl, label, expiresAt, tokenHash);
            try {
                Link saved = inserter.insert(candidate);
                return new CreateLinkResponse(saved.getId(), saved.getCode(), shortUrl(saved.getCode()),
                        saved.getOriginalUrl(), saved.getLabel(), saved.getExpiresAt(),
                        saved.getCreatedAt(), token);
            } catch (DataIntegrityViolationException collision) {
                // The database is the only arbiter of uniqueness (IRD-001 section 3). A
                // read-then-write check would leave a race window under concurrency, so the
                // violation is the signal rather than a symptom of a missing check.
                log.warn("Short-code collision on attempt {} of {}", attempt, attempts);
            }
        }

        // Exhausting the budget is a real fault, not a user error: with 62^7 codes it means the
        // generator, the column or the table is wrong. 500, never 409 - see IRD-001 section 5.
        log.error("Could not generate a unique short code after {} attempts", attempts);
        throw new ApiException(ErrorCode.INTERNAL_ERROR);
    }

    // ---------------------------------------------------------------- redirect

    /**
     * FR-3. Resolves a code for the redirect path, in the exact order IRD-001 section 6 lays
     * out: missing, then disabled, then expired.
     *
     * <p>The order is part of the contract, not an implementation detail. A link that was
     * disabled and has also passed its expiry reports LINK_DISABLED, because that is the thing
     * its owner did and the thing a dashboard should show.
     */
    @Transactional(readOnly = true)
    public Link resolveForRedirect(String code) {
        Link link = links.findByCode(code).orElseThrow(ApiException::notFound);
        if (!link.isActive()) {
            throw new ApiException(ErrorCode.LINK_DISABLED);
        }
        if (link.isExpiredAt(Instant.now())) {
            throw new ApiException(ErrorCode.LINK_EXPIRED);
        }
        return link;
    }

    // -------------------------------------------------------------- management

    /** FR-8. 200 for the owner, 404 for everyone else - including for a link that never existed. */
    @Transactional(readOnly = true)
    public LinkResponse get(String rawId, String presentedToken) {
        Link link = requireOwned(rawId, presentedToken);
        return new LinkResponse(link.getId(), link.getCode(), shortUrl(link.getCode()),
                link.getOriginalUrl(), link.getLabel(), link.isActive(), link.getExpiresAt(),
                link.getCreatedAt());
    }

    /**
     * FR-6. Soft delete: the row stays and only is_active flips, so historical statistics
     * survive and the code can never be reissued to a different destination.
     */
    @Transactional
    public void disable(String rawId, String presentedToken) {
        Link link = requireOwned(rawId, presentedToken);
        if (link.isActive()) {
            link.disable();
            links.save(link);
        }
        // Already disabled is still 204. DELETE is idempotent: the caller asked for a state and
        // that state holds, so reporting a failure would only invite a pointless retry.
    }

    /**
     * FR-5 and FR-9. Total and per-day counts over a range, grouped in the configured reporting
     * timezone rather than in UTC.
     */
    @Transactional(readOnly = true)
    public StatsResponse stats(String rawId, String presentedToken, LocalDate from, LocalDate to) {
        Link link = requireOwned(rawId, presentedToken);
        ZoneId zone = properties.reportZone();

        LocalDate today = LocalDate.now(zone);
        LocalDate effectiveTo = to != null ? to : today;
        // minusDays(29) rather than 30: the range is inclusive at both ends, so 29 days back
        // plus today is exactly the 30 days IRD-001 section 4 promises.
        LocalDate effectiveFrom = from != null ? from : effectiveTo.minusDays(DEFAULT_RANGE_DAYS - 1L);

        if (effectiveFrom.isAfter(effectiveTo)) {
            throw ApiException.validation("from must not be after to");
        }
        long span = ChronoUnit.DAYS.between(effectiveFrom, effectiveTo) + 1;
        if (span > properties.statsMaxRangeDays()) {
            // An unbounded range invites a full-table scan on the same database the redirect
            // path uses, so the bound protects the hot path rather than the report.
            throw ApiException.validation("range must not exceed " + properties.statsMaxRangeDays() + " days");
        }

        // Half-open interval in UTC instants: the first moment of the first local day, up to but
        // excluding the first moment of the day after the last local day.
        Instant fromInstant = effectiveFrom.atStartOfDay(zone).toInstant();
        Instant toInstant = effectiveTo.plusDays(1).atStartOfDay(zone).toInstant();

        Map<LocalDate, Long> counts = new HashMap<>();
        for (ClickStatsRepository.DailyCount row : clickStats.dailyCounts(
                link.getId(), properties.reportTimezone(), fromInstant, toInstant)) {
            counts.put(row.day(), row.clicks());
        }

        // Every requested day appears, including the empty ones. A chart built from sparse rows
        // draws a straight line across a gap and reads as steady traffic where there was none.
        List<DailyClicks> daily = new ArrayList<>();
        long total = 0;
        for (LocalDate day = effectiveFrom; !day.isAfter(effectiveTo); day = day.plusDays(1)) {
            long clicks = counts.getOrDefault(day, 0L);
            daily.add(new DailyClicks(day, clicks));
            total += clicks;
        }

        // The total is the sum of the buckets rather than a separate COUNT(*), so the two can
        // never disagree inside one response.
        return new StatsResponse(link.getId(), link.getCode(), link.getLabel(),
                properties.reportTimezone(), total, daily);
    }

    // ------------------------------------------------------------------ shared

    /**
     * The single ownership gate for all three management endpoints - IRD-001 section 4.
     *
     * <p>Every failure is the same 404 LINK_NOT_FOUND: a malformed id, an id that was never
     * issued, a missing token and a token belonging to another link are indistinguishable from
     * outside. A 401 would confirm that the identifier is real and merely inaccessible, which is
     * exactly the signal an enumerating attacker is looking for.
     */
    private Link requireOwned(String rawId, String presentedToken) {
        UUID id = parseId(rawId);
        Link link = links.findById(id).orElseThrow(ApiException::notFound);
        if (!manageTokens.matches(presentedToken, link.getManageTokenHash())) {
            // Logged without the id and without any part of the token. A rejected attempt is
            // worth counting, but writing either value here would put a credential or an
            // enumeration target into the log stream (IRD-003 section 8).
            log.info("Rejected a management request with a missing or non-matching manage token");
            throw ApiException.notFound();
        }
        return link;
    }

    /**
     * The id is parsed here rather than by Spring precisely so that a malformed id produces the
     * same 404 as an unknown one. Declaring the path variable as a UUID would make Spring answer
     * 400, which tells a prober that their guess was merely the wrong shape.
     */
    private static UUID parseId(String rawId) {
        if (rawId == null) {
            throw ApiException.notFound();
        }
        try {
            return UUID.fromString(rawId);
        } catch (IllegalArgumentException malformed) {
            throw ApiException.notFound();
        }
    }

    /** The one place a short URL is assembled, from the one place the domain is configured. */
    private String shortUrl(String code) {
        String base = properties.shortDomain();
        String trimmed = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        return trimmed + "/r/" + code;
    }
}

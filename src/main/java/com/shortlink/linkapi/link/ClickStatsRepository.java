package com.shortlink.linkapi.link;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The per-day click breakdown behind GET /links/{id}/stats - FR-9 and IRD-001 section 4.
 *
 * <p>Written with JdbcTemplate rather than JPA on purpose. The query is an aggregation over a
 * timezone conversion; there is no entity to hydrate, and expressing it through JPQL would hide
 * the one line that matters behind a mapping layer.
 *
 * <p><b>The day-boundary rule.</b> Rows are stored in UTC. A click at 23:30 in Ho Chi Minh City
 * is 16:30 UTC the same day, but a click at 07:30 the next morning is 00:30 UTC - so grouping
 * by the UTC date silently moves every evening click in the country onto the following day and
 * makes the sellers chart wrong by seven hours. AT TIME ZONE converts each instant to local
 * wall-clock time before the date is taken.
 *
 * <p>Storing local time instead would be the wrong fix: it loses the unambiguous instant, and
 * changing the reporting zone later would require rewriting history rather than re-running the
 * query.
 */
@Repository
public class ClickStatsRepository {

    private static final String DAILY_SQL = """
            SELECT (c.clicked_at AT TIME ZONE CAST(? AS text))::date AS day,
                   COUNT(*)                                          AS clicks
              FROM shortlink.click c
             WHERE c.link_id = ?
               AND c.clicked_at >= ?
               AND c.clicked_at <  ?
             GROUP BY day
             ORDER BY day
            """;

    private final JdbcTemplate jdbc;

    public ClickStatsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param fromInclusive start of the first reported local day, as an instant
     * @param toExclusive   start of the day after the last reported local day, as an instant.
     *                      Half-open on purpose: a BETWEEN over timestamps either drops the last
     *                      day entirely or includes a sliver of the next one, depending on
     *                      precision, and the bug only shows up for clicks near midnight.
     * @return one row per local day that actually has clicks; days with none are absent and are
     *         filled in by the service, so the database is never asked to generate a calendar
     */
    public List<DailyCount> dailyCounts(UUID linkId, String zoneId, Instant fromInclusive, Instant toExclusive) {
        return jdbc.query(DAILY_SQL,
                (rs, rowNum) -> new DailyCount(rs.getObject("day", Date.class).toLocalDate(),
                        rs.getLong("clicks")),
                zoneId,
                linkId,
                OffsetDateTime.ofInstant(fromInclusive, ZoneOffset.UTC),
                OffsetDateTime.ofInstant(toExclusive, ZoneOffset.UTC));
    }

    public record DailyCount(LocalDate day, long clicks) {}
}

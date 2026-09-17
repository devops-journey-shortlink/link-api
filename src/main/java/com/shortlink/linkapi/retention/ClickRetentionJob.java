package com.shortlink.linkapi.retention;

import com.shortlink.linkapi.config.AppProperties;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Deletes click rows older than the retention window - NFR-5 and IRD-003 section 9.
 *
 * <p>An append-only table with no retention policy is a disk-full incident waiting for a date,
 * and the disk it fills is the one the redirect path depends on.
 *
 * <p><b>Why the advisory lock is not optional.</b> This job lives inside link-api, and link-api
 * runs as several identical replicas. "Once a day" is trivial on one machine and becomes a
 * distributed problem the moment there are two: every replica scheduler fires at the same
 * moment and every one of them starts deleting. The result is redundant load on the hot path
 * database, contending locks, and a duration graph nobody can interpret. A PostgreSQL advisory
 * lock is the cheapest correct answer, because the database is already shared by every replica
 * and already arbitrates concurrency - adding a second coordination system would be a larger
 * change than the problem deserves.
 *
 * <p>The general rule to carry into Week 3: any scheduled work inside a horizontally scaled
 * service needs an election, a lock, or a separate single-instance runner. In Kubernetes a
 * CronJob is the better fit once the work grows beyond one query.
 *
 * <p><b>Why the whole job runs on one Connection.</b> pg_try_advisory_lock is scoped to the
 * database <i>session</i>, and every JdbcTemplate call borrows a connection from the pool
 * independently. Locking through one call and unlocking through another would release a lock
 * the second connection never held - the unlock returns false, the real lock stays held until
 * that pooled connection is eventually discarded, and retention silently stops running on every
 * replica from then on. Holding one connection for the whole job is what makes lock and unlock
 * refer to the same session.
 *
 * <p><b>Why batches.</b> A single DELETE over millions of rows holds row locks long enough to
 * slow the hot path, which is the exact trade this system refuses to make everywhere else. With
 * autocommit on, each batch commits on its own and releases its locks before the next starts.
 */
@Component
@ConditionalOnProperty(name = "app.retention.enabled", havingValue = "true", matchIfMissing = true)
public class ClickRetentionJob {

    private static final Logger log = LoggerFactory.getLogger(ClickRetentionJob.class);

    /**
     * Deletes by primary key from a bounded subquery. Putting the LIMIT in the subquery is what
     * bounds the batch: DELETE itself takes no LIMIT in PostgreSQL.
     */
    private static final String DELETE_BATCH_SQL = """
            DELETE FROM shortlink.click
             WHERE id IN (SELECT id
                            FROM shortlink.click
                           WHERE clicked_at < ?
                           ORDER BY id
                           LIMIT ?)
            """;

    private final JdbcTemplate jdbc;
    private final AppProperties.Retention config;

    public ClickRetentionJob(JdbcTemplate jdbc, AppProperties properties) {
        this.jdbc = jdbc;
        this.config = properties.retention();
    }

    /**
     * Runs on the configured cron in the reporting timezone, so "off-peak" means off-peak where
     * the sellers are rather than in UTC.
     */
    @Scheduled(cron = "${app.retention.cron}", zone = "${app.report-timezone}")
    public void run() {
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            runOn(connection);
            return null;
        });
    }

    private void runOn(Connection connection) throws java.sql.SQLException {
        Instant startedAt = Instant.now();
        Instant cutoff = startedAt.minus(config.days(), ChronoUnit.DAYS);

        if (!tryLock(connection)) {
            // Not a failure. Another replica is doing the work, and saying so is what makes the
            // log readable on a multi-replica deployment (IRD-003 section 9).
            log.info("Click retention skipped - another replica holds the advisory lock");
            return;
        }

        long deletedTotal = 0;
        try {
            int deleted;
            do {
                try (PreparedStatement statement = connection.prepareStatement(DELETE_BATCH_SQL)) {
                    statement.setObject(1, OffsetDateTime.ofInstant(cutoff, ZoneOffset.UTC));
                    statement.setInt(2, config.batchSize());
                    deleted = statement.executeUpdate();
                }
                deletedTotal += deleted;
            } while (deleted > 0);
            // Idempotent by construction: a second run finds nothing older than the cutoff and
            // deletes zero rows on its first batch.
            log.info("Click retention finished - deleted {} rows older than {} days in {} ms",
                    deletedTotal, config.days(), Instant.now().toEpochMilli() - startedAt.toEpochMilli());
        } catch (RuntimeException | java.sql.SQLException e) {
            log.error("Click retention failed after deleting {} rows", deletedTotal, e);
        } finally {
            unlock(connection);
        }
    }

    private boolean tryLock(Connection connection) throws java.sql.SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT pg_try_advisory_lock(?)")) {
            statement.setLong(1, config.lockKey());
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() && rs.getBoolean(1);
            }
        }
    }

    /**
     * Released in a finally block. An advisory lock survives until the session ends, so a leaked
     * one disables retention for as long as this pooled connection lives.
     */
    private void unlock(Connection connection) {
        try (PreparedStatement statement = connection.prepareStatement("SELECT pg_advisory_unlock(?)")) {
            statement.setLong(1, config.lockKey());
            statement.execute();
        } catch (java.sql.SQLException e) {
            log.error("Could not release the click-retention advisory lock", e);
        }
    }
}

package com.shortlink.linkapi.retention;

import static org.assertj.core.api.Assertions.assertThat;

import com.shortlink.linkapi.support.AbstractIntegrationTest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/**
 * The 90-day retention job - NFR-5 and IRD-003 section 9.
 *
 * <p>The batch size is forced down to 2 so that a handful of rows takes several batches. With
 * the production default of 5000 a test of this size would always fit in one statement, and the
 * loop that actually bounds the lock duration would never execute.
 */
@TestPropertySource(properties = {
        "app.retention.enabled=true",
        "app.retention.days=90",
        "app.retention.batch-size=2"
})
class ClickRetentionIT extends AbstractIntegrationTest {

    private static final String TOKEN_HASH = "0".repeat(64);

    @Autowired
    ClickRetentionJob job;

    @Test
    @DisplayName("rows older than the window are deleted in batches, recent rows are kept, and a second run is a no-op")
    void deletesOnlyRowsOutsideTheWindow() {
        UUID id = seedLink("ret0001", "https://shop.example.com/p", "facebook", true, null, TOKEN_HASH);
        Instant now = Instant.now();

        // Five rows outside the window, deliberately more than one batch.
        for (int i = 0; i < 5; i++) {
            seedClick(id, now.minus(91 + i, ChronoUnit.DAYS));
        }
        // Two inside it, including one a single hour short of the boundary.
        seedClick(id, now.minus(89, ChronoUnit.DAYS));
        seedClick(id, now.minus(90, ChronoUnit.DAYS).plus(1, ChronoUnit.HOURS));

        assertThat(countClicks(id)).isEqualTo(7);

        job.run();
        assertThat(countClicks(id)).isEqualTo(2);

        // Idempotent: running it twice changes nothing the second time, which is what makes it
        // safe to retry after a failure or to run by hand during an incident.
        job.run();
        assertThat(countClicks(id)).isEqualTo(2);
    }

    @Test
    @DisplayName("the advisory lock is released after a run, so the next run is not locked out by the last")
    void releasesTheAdvisoryLock() {
        job.run();

        // pg_try_advisory_lock is session-scoped, and the job borrows one pooled connection for
        // its whole run precisely so that lock and unlock hit the same session. If the unlock
        // had leaked, this second run would find the lock held and skip - and retention would
        // then be dead for as long as that pooled connection lived.
        UUID id = seedLink("ret0002", "https://shop.example.com/p", null, true, null, TOKEN_HASH);
        seedClick(id, Instant.now().minus(120, ChronoUnit.DAYS));

        job.run();
        assertThat(countClicks(id)).isZero();
    }
}

package com.shortlink.linkapi.link;

import com.shortlink.linkapi.config.AppProperties;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Asynchronous, best-effort click recording - IRD-001 section 7.
 *
 * <p>This class exists to enforce one rule from DOP-001: a failure to record a click must never
 * turn a successful redirect into an error. Everything below follows from that.
 *
 * <p><b>Why an executor rather than a direct write.</b> The redirect is the hot path and the
 * insert is optional work. Writing the click inline would add the database round trip to every
 * visitor's latency and, worse, would make a slow or unreachable database a slow or failing
 * redirect. The request thread hands the task over and returns.
 *
 * <p><b>Why the queue is bounded.</b> An unbounded queue does not remove the failure, it moves
 * it: if clicks arrive faster than they can be written, the queue grows until the JVM runs out
 * of heap and the process dies - taking the redirect path down to protect analytics, which is
 * exactly backwards. A bounded queue drops the overflow, logs it, and keeps serving.
 *
 * <p><b>Why the rejection policy is not CallerRuns.</b> The obvious way to handle a full queue
 * is to let the submitting thread do the work. That would make the request thread wait on the
 * database write under exactly the conditions where the database is already struggling, which
 * is the one thing this class exists to prevent.
 *
 * <p><b>Why shutdown is drained.</b> The buffer lives in memory, so a pod killed during a
 * rolling deployment loses whatever it holds. Deployments are frequent enough that ignoring
 * this would quietly breach the "under 1% of clicks lost" target in DOP-001. Week 4 replaces
 * the in-process buffer with a durable queue, which is the real fix; the grace period is the
 * cheap one that works until then.
 */
@Component
public class ClickRecorder {

    private static final Logger log = LoggerFactory.getLogger(ClickRecorder.class);

    private final ClickWriter writer;
    private final IpHasher ipHasher;
    private final ThreadPoolExecutor executor;
    private final int shutdownGraceSeconds;
    private final AtomicLong dropped = new AtomicLong();

    public ClickRecorder(ClickWriter writer, IpHasher ipHasher, AppProperties properties) {
        this.writer = writer;
        this.ipHasher = ipHasher;
        AppProperties.Click config = properties.click();
        this.shutdownGraceSeconds = config.shutdownGraceSeconds();
        this.executor = new ThreadPoolExecutor(
                config.threads(), config.threads(),
                0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(config.queueCapacity()),
                runnable -> {
                    Thread thread = new Thread(runnable, "click-recorder");
                    // Daemon so a stuck recorder can never be the reason the JVM refuses to
                    // exit. The drain in shutdown() is what gives pending work its chance.
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy());
    }

    /**
     * Queues one click. Never throws: every failure mode - a full queue, a rejected task, a
     * broken hash - is absorbed here so that no caller on the redirect path has to handle it.
     *
     * @param userAgent raw User-Agent header, truncated to the column width
     * @param clientIp  raw client IP, hashed here and never stored or logged in clear text
     */
    public void record(UUID linkId, String userAgent, String clientIp) {
        Instant clickedAt = Instant.now();
        String ipHash = ipHasher.hash(clientIp);
        String truncatedAgent = truncate(userAgent);
        try {
            executor.execute(() -> {
                try {
                    writer.write(linkId, clickedAt, truncatedAgent, ipHash);
                } catch (RuntimeException e) {
                    // Logged and dropped. WARN, not ERROR: a lost analytics row is a degraded
                    // report, not a broken service, and IRD-003 section 8 reserves ERROR for
                    // faults that should page someone.
                    log.warn("Dropped a click for link {} - the write failed", linkId, e);
                }
            });
        } catch (RuntimeException rejected) {
            long total = dropped.incrementAndGet();
            log.warn("Click queue is full - dropped a click for link {} ({} dropped so far)", linkId, total);
        }
    }

    /**
     * Drains the executor within the configured grace period and reports whatever could not be
     * written, so that a deployment which loses clicks leaves evidence rather than a silent gap
     * in the chart (IRD-001 section 7).
     */
    @PreDestroy
    void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(shutdownGraceSeconds, TimeUnit.SECONDS)) {
                List<Runnable> abandoned = executor.shutdownNow();
                log.warn("Click executor did not drain within {}s - {} pending clicks dropped",
                        shutdownGraceSeconds, abandoned.size());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Interrupted while draining the click executor - {} pending clicks dropped",
                    executor.shutdownNow().size());
        }
    }

    private static String truncate(String userAgent) {
        if (userAgent == null) {
            return null;
        }
        return userAgent.length() <= 512 ? userAgent : userAgent.substring(0, 512);
    }
}

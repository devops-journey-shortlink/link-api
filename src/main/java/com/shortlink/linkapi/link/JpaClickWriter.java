package com.shortlink.linkapi.link;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Appends one row per redirect.
 *
 * <p>Transactional in its own right because it runs on a background thread. A thread taken from
 * the click executor carries none of the request context, so there is no ambient transaction to
 * join and the write needs its own.
 */
@Component
public class JpaClickWriter implements ClickWriter {

    private final ClickRepository clicks;

    public JpaClickWriter(ClickRepository clicks) {
        this.clicks = clicks;
    }

    @Override
    @Transactional
    public void write(UUID linkId, Instant clickedAt, String userAgent, String ipHash) {
        clicks.save(new Click(linkId, clickedAt, userAgent, ipHash));
    }
}

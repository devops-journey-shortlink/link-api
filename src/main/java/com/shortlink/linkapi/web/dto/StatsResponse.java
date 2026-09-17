package com.shortlink.linkapi.web.dto;

import java.util.List;
import java.util.UUID;

/**
 * 200 body of GET /links/{id}/stats - IRD-001 section 4.
 *
 * <p>The timezone is echoed back so that no reader has to guess which zone the dates are in.
 * Without it, a per-day chart is a set of numbers next to dates that could be off by a day, and
 * the only way to find out is to read the server configuration.
 */
public record StatsResponse(
        UUID linkId,
        String code,
        String label,
        String timezone,
        long totalClicks,
        List<DailyClicks> daily) {}

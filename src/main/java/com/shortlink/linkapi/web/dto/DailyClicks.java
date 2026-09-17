package com.shortlink.linkapi.web.dto;

import java.time.LocalDate;

/**
 * One bucket of the per-day breakdown. A LocalDate, not an Instant: this is a calendar day in
 * the reporting timezone, and an instant would invite the reader to convert it again.
 */
public record DailyClicks(LocalDate date, long clicks) {}

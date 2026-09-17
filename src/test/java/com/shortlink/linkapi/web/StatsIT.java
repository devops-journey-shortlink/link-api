package com.shortlink.linkapi.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shortlink.linkapi.link.ManageTokens;
import com.shortlink.linkapi.support.AbstractIntegrationTest;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** GET /links/{id}/stats - DOP-001 AC-10 and AC-11, FR-5 and FR-9. */
class StatsIT extends AbstractIntegrationTest {

    private static final ZoneId SAIGON = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String TOKEN = "a".repeat(64);

    private final ManageTokens tokens = new ManageTokens();

    @Test
    @DisplayName("AC-10: stats return the total and a per-day breakdown for the requested range")
    void reportsTotalAndPerDayBreakdown() throws Exception {
        UUID id = seedOwnedLink("sta0001");
        LocalDate day1 = LocalDate.of(2026, 9, 10);
        LocalDate day2 = LocalDate.of(2026, 9, 11);

        seedClick(id, day1.atTime(9, 0).atZone(SAIGON).toInstant());
        seedClick(id, day1.atTime(20, 0).atZone(SAIGON).toInstant());
        seedClick(id, day2.atTime(12, 0).atZone(SAIGON).toInstant());

        mockMvc.perform(get("/links/" + id + "/stats")
                        .header("X-Manage-Token", TOKEN)
                        .param("from", "2026-09-10")
                        .param("to", "2026-09-12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timezone").value("Asia/Ho_Chi_Minh"))
                .andExpect(jsonPath("$.totalClicks").value(3))
                // Three days requested, three buckets returned - including the empty one, so a
                // chart drawn from this cannot imply traffic across a gap.
                .andExpect(jsonPath("$.daily.length()").value(3))
                .andExpect(jsonPath("$.daily[0].date").value("2026-09-10"))
                .andExpect(jsonPath("$.daily[0].clicks").value(2))
                .andExpect(jsonPath("$.daily[1].clicks").value(1))
                .andExpect(jsonPath("$.daily[2].clicks").value(0));
    }

    @Test
    @DisplayName("AC-11: a click at 23:30 Asia/Ho_Chi_Minh counts on that local date, not the next UTC one")
    void groupsByReportingTimezoneRatherThanUtc() throws Exception {
        UUID id = seedOwnedLink("sta0002");
        LocalDate localDay = LocalDate.of(2026, 9, 14);

        // 23:30 GMT+7 is 16:30 UTC the same day, so this one alone would pass even with a UTC
        // grouping. The 00:30 click the next local morning is 17:30 UTC on the 14th, and THAT is
        // the one that moves: a UTC grouping would report both on 2026-09-14.
        seedClick(id, localDay.atTime(LocalTime.of(23, 30)).atZone(SAIGON).toInstant());
        seedClick(id, localDay.plusDays(1).atTime(LocalTime.of(0, 30)).atZone(SAIGON).toInstant());

        mockMvc.perform(get("/links/" + id + "/stats")
                        .header("X-Manage-Token", TOKEN)
                        .param("from", "2026-09-14")
                        .param("to", "2026-09-15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalClicks").value(2))
                .andExpect(jsonPath("$.daily[0].date").value("2026-09-14"))
                .andExpect(jsonPath("$.daily[0].clicks").value(1))
                .andExpect(jsonPath("$.daily[1].date").value("2026-09-15"))
                .andExpect(jsonPath("$.daily[1].clicks").value(1));
    }

    @Test
    @DisplayName("a range wider than APP_STATS_MAX_RANGE_DAYS is rejected with 400 VALIDATION_FAILED")
    void rejectsTooWideARange() throws Exception {
        UUID id = seedOwnedLink("sta0003");

        mockMvc.perform(get("/links/" + id + "/stats")
                        .header("X-Manage-Token", TOKEN)
                        .param("from", "2020-01-01")
                        .param("to", "2026-01-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("from after to is 400, and an unparseable date is 400 as well")
    void rejectsIncoherentRange() throws Exception {
        UUID id = seedOwnedLink("sta0004");

        mockMvc.perform(get("/links/" + id + "/stats")
                        .header("X-Manage-Token", TOKEN)
                        .param("from", "2026-09-12")
                        .param("to", "2026-09-10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mockMvc.perform(get("/links/" + id + "/stats")
                        .header("X-Manage-Token", TOKEN)
                        .param("from", "last-tuesday"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("with no range at all, the last 30 local days are reported")
    void defaultsToThirtyDays() throws Exception {
        UUID id = seedOwnedLink("sta0005");
        seedClick(id, LocalDate.now(SAIGON).atTime(10, 0).atZone(SAIGON).toInstant());

        mockMvc.perform(get("/links/" + id + "/stats").header("X-Manage-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.daily.length()").value(30))
                .andExpect(jsonPath("$.totalClicks").value(1));
    }

    private UUID seedOwnedLink(String code) {
        return seedLink(code, "https://shop.example.com/p", "facebook", true, null, tokens.hash(TOKEN));
    }
}

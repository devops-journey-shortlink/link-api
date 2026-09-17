package com.shortlink.linkapi.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shortlink.linkapi.support.AbstractIntegrationTest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** GET /r/{code} - DOP-001 AC-4, AC-7, AC-8, AC-9; sprint-01 T-10 and T-11. */
class RedirectIT extends AbstractIntegrationTest {

    private static final String TOKEN_HASH = "0".repeat(64);

    @Test
    @DisplayName("AC-4: an active code answers 302 with Location, Cache-Control no-store and no body")
    void redirectsWithNoStore() throws Exception {
        seedLink("abc1234", "https://shop.example.com/product/1", "facebook", true, null, TOKEN_HASH);

        mockMvc.perform(get("/r/abc1234"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "https://shop.example.com/product/1"))
                // 301 would be cached by the browser, which would both stop the click counting
                // and make the destination unchangeable. Asserted because it is the single
                // decision in IRD-001 most likely to be undone by a well-meaning edit.
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).isEmpty());
    }

    @Test
    @DisplayName("AC-7: a code that was never issued answers 404 LINK_NOT_FOUND")
    void unknownCodeIs404() throws Exception {
        mockMvc.perform(get("/r/zzzzzzz"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LINK_NOT_FOUND"));
    }

    @Test
    @DisplayName("AC-8: a code past its expiresAt answers 410 LINK_EXPIRED")
    void expiredCodeIs410() throws Exception {
        seedLink("exp1234", "https://shop.example.com/old", "facebook", true,
                Instant.now().minus(1, ChronoUnit.HOURS), TOKEN_HASH);

        mockMvc.perform(get("/r/exp1234"))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("LINK_EXPIRED"));
    }

    @Test
    @DisplayName("AC-9: a disabled code answers 410 LINK_DISABLED")
    void disabledCodeIs410() throws Exception {
        seedLink("dis1234", "https://shop.example.com/gone", "zalo", false, null, TOKEN_HASH);

        mockMvc.perform(get("/r/dis1234"))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("LINK_DISABLED"));
    }

    @Test
    @DisplayName("a link that is both disabled and expired reports LINK_DISABLED, the owner action")
    void disabledWinsOverExpired() throws Exception {
        seedLink("both123", "https://shop.example.com/x", null, false,
                Instant.now().minus(1, ChronoUnit.DAYS), TOKEN_HASH);

        mockMvc.perform(get("/r/both123"))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("LINK_DISABLED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab-cd", "abcdefghijk", "a.b", "abc_def"})
    @DisplayName("a malformed code answers 404 without echoing the input, so probing reveals nothing")
    void malformedCodeIs404(String code) throws Exception {
        mockMvc.perform(get("/r/" + code))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LINK_NOT_FOUND"))
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .doesNotContain(code));
    }
}

package com.shortlink.linkapi.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shortlink.linkapi.link.ClickWriter;
import com.shortlink.linkapi.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Sprint 1 task T-13 and DOP-001 AC-6 - the most important test in the sprint.
 *
 * <p>It is the only test that proves the central design decision of the whole product: analytics
 * is optional, the redirect is not. Every other guarantee in DOP-001 is about producing a
 * correct answer; this one is about which of two features is allowed to fail first. If it ever
 * goes red, a broken click write can take down every published link on Facebook, Zalo and every
 * printed QR code - and the outage would look like a shortener failure rather than an analytics
 * one.
 *
 * <p>The ClickWriter seam exists for this test and for nothing else. That is a fair price:
 * without a way to fail the write on purpose, the guarantee could only be checked by breaking
 * the database by hand, which means in practice it would never be checked at all.
 */
class ClickFailureIsolationIT extends AbstractIntegrationTest {

    private static final String TOKEN_HASH = "0".repeat(64);

    @MockitoBean
    ClickWriter clickWriter;

    @BeforeEach
    void makeEveryClickWriteFail() {
        willThrow(new DataAccessResourceFailureException("click table is unreachable"))
                .given(clickWriter).write(any(), any(), any(), any());
    }

    @Test
    @DisplayName("AC-6: with click recording failing on every call, the redirect still returns 302")
    void redirectSurvivesAFailingClickWrite() throws Exception {
        seedLink("fail001", "https://shop.example.com/still-works", "facebook", true, null, TOKEN_HASH);

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(get("/r/fail001"))
                    .andExpect(status().isFound())
                    .andExpect(header().string("Location", "https://shop.example.com/still-works"))
                    .andExpect(header().string("Cache-Control", "no-store"));
        }

        // And the failure left no click rows behind, so a degraded report is the only symptom.
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shortlink.click", Long.class)).isZero();
    }
}

package com.shortlink.linkapi.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shortlink.linkapi.support.AbstractIntegrationTest;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

/** Click recording - DOP-001 AC-5, sprint-01 T-12. */
class ClickRecordingIT extends AbstractIntegrationTest {

    private static final String TOKEN_HASH = "0".repeat(64);

    @Test
    @DisplayName("AC-5: a redirect appends exactly one timestamped click row")
    void recordsOneClickPerRedirect() throws Exception {
        UUID id = seedLink("clk0001", "https://shop.example.com/p", "facebook", true, null, TOKEN_HASH);

        mockMvc.perform(get("/r/clk0001")).andExpect(status().isFound());

        // Polled rather than slept on. The write happens on the click executor, so asserting
        // immediately would be a race and a fixed sleep would be a slow race.
        await().atMost(Duration.ofSeconds(5)).until(() -> countClicks(id) == 1);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM shortlink.click WHERE link_id = ? AND clicked_at IS NOT NULL",
                Long.class, id)).isEqualTo(1L);
    }

    @Test
    @DisplayName("three redirects record three rows, because clicks are events and not a counter")
    void recordsOneRowPerEvent() throws Exception {
        UUID id = seedLink("clk0002", "https://shop.example.com/p", null, true, null, TOKEN_HASH);

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/r/clk0002")).andExpect(status().isFound());
        }

        await().atMost(Duration.ofSeconds(5)).until(() -> countClicks(id) == 3);
    }

    @Test
    @DisplayName("NFR-7: the visitor IP is stored only as a 64-character hash, never in clear text")
    void storesHashedIpOnly() throws Exception {
        UUID id = seedLink("clk0003", "https://shop.example.com/p", null, true, null, TOKEN_HASH);

        mockMvc.perform(get("/r/clk0003")
                        .with(request -> {
                            request.setRemoteAddr("203.0.113.42");
                            return request;
                        })
                        .header(HttpHeaders.USER_AGENT, "Mozilla/5.0 (test)"))
                .andExpect(status().isFound());

        await().atMost(Duration.ofSeconds(5)).until(() -> countClicks(id) == 1);

        String ipHash = jdbc.queryForObject(
                "SELECT ip_hash FROM shortlink.click WHERE link_id = ?", String.class, id);
        assertThat(ipHash).isNotNull();
        assertThat(ipHash.trim()).hasSize(64).matches("[0-9a-f]{64}");
        assertThat(ipHash).doesNotContain("203.0.113.42");

        String userAgent = jdbc.queryForObject(
                "SELECT user_agent FROM shortlink.click WHERE link_id = ?", String.class, id);
        assertThat(userAgent).isEqualTo("Mozilla/5.0 (test)");
    }
}

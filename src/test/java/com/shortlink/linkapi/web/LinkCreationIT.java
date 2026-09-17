package com.shortlink.linkapi.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shortlink.linkapi.support.AbstractIntegrationTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/** POST /links - DOP-001 AC-1 and AC-3, sprint-01 T-07 and T-09. */
class LinkCreationIT extends AbstractIntegrationTest {

    @Autowired
    ObjectMapper json;

    @Test
    @DisplayName("AC-1: a valid URL labelled facebook returns 201 with a 7-character code, a full shortUrl and a manageToken")
    void createsLabelledLink() throws Exception {
        MvcResult result = mockMvc.perform(post("/links")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("https://shop.example.com/product/123", "facebook")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").isString())
                .andExpect(jsonPath("$.label").value("facebook"))
                .andExpect(jsonPath("$.manageToken").isString())
                .andReturn();

        JsonNode created = json.readTree(result.getResponse().getContentAsString());
        assertThat(created.get("code").asText()).hasSize(7).matches("[A-Za-z0-9]{7}");
        // The base domain comes from APP_SHORT_DOMAIN and lives in one place, so the UI never
        // assembles a short URL itself (IRD-002 section 5).
        assertThat(created.get("shortUrl").asText())
                .isEqualTo("http://localhost:8080/r/" + created.get("code").asText());
        assertThat(created.get("manageToken").asText()).hasSize(64);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shortlink.link", Long.class)).isEqualTo(1L);
    }

    @Test
    @DisplayName("AC-3: the same destination with two labels yields two different codes that both resolve")
    void sameUrlWithTwoLabelsYieldsTwoCodes() throws Exception {
        String url = "https://shop.example.com/product/123";
        String facebookCode = create(url, "facebook").get("code").asText();
        String zaloCode = create(url, "zalo").get("code").asText();

        assertThat(facebookCode).isNotEqualTo(zaloCode);

        for (String code : List.of(facebookCode, zaloCode)) {
            mockMvc.perform(get("/r/" + code))
                    .andExpect(status().isFound())
                    .andExpect(result -> assertThat(result.getResponse().getHeader("Location")).isEqualTo(url));
        }
    }

    @Test
    @DisplayName("the manage token is stored only as a hash and never appears in a later response")
    void manageTokenIsNeverPersistedInClearText() throws Exception {
        JsonNode created = create("https://shop.example.com/a", "facebook");
        String token = created.get("manageToken").asText();
        String id = created.get("id").asText();

        String storedHash = jdbc.queryForObject(
                "SELECT manage_token_hash FROM shortlink.link WHERE id = ?::uuid", String.class, id);
        assertThat(storedHash).isNotNull().doesNotContain(token);

        // GET /links/{id} has no manageToken field at all - that is why it uses its own record
        // rather than reusing the creation response with a null token.
        mockMvc.perform(get("/links/" + id).header("X-Manage-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.manageToken").doesNotExist());
    }

    @Test
    @DisplayName("each validation rule returns 400 VALIDATION_FAILED in the shared envelope")
    void rejectsInvalidInput() throws Exception {
        assertRejected(body("ftp://example.com/x", null), 400, "VALIDATION_FAILED");
        assertRejected(body("http://localhost:8080/r/loop", null), 400, "VALIDATION_FAILED");
        assertRejected(body("https://example.com/?q=" + "x".repeat(2100), null), 400, "VALIDATION_FAILED");
        assertRejected(body("https://example.com", "x".repeat(51)), 400, "VALIDATION_FAILED");
        assertRejected(body(null, "facebook"), 400, "VALIDATION_FAILED");
        assertRejected("{ not json", 400, "VALIDATION_FAILED");
    }

    @Test
    @DisplayName("a past expiresAt is 422 EXPIRES_IN_PAST, because the request was well formed")
    void rejectsPastExpiryWith422() throws Exception {
        String payload = json.writeValueAsString(Map.of(
                "originalUrl", "https://example.com",
                "expiresAt", "2020-01-01T00:00:00Z"));
        assertRejected(payload, 422, "EXPIRES_IN_PAST");
    }

    private void assertRejected(String payload, int expectedStatus, String expectedCode) throws Exception {
        mockMvc.perform(post("/links").contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.code").value(expectedCode))
                .andExpect(jsonPath("$.message").isString());
    }

    private JsonNode create(String url, String label) throws Exception {
        MvcResult result = mockMvc.perform(post("/links")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(url, label)))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    private String body(String url, String label) throws Exception {
        StringBuilder sb = new StringBuilder("{");
        if (url != null) {
            sb.append("\"originalUrl\":").append(json.writeValueAsString(url));
        }
        if (label != null) {
            if (url != null) {
                sb.append(",");
            }
            sb.append("\"label\":").append(json.writeValueAsString(label));
        }
        return sb.append("}").toString();
    }
}

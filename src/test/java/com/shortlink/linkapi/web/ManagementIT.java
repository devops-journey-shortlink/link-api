package com.shortlink.linkapi.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shortlink.linkapi.support.AbstractIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Ownership and the management endpoints - DOP-001 AC-2 and AC-12, IRD-001 section 4.
 *
 * <p>Every negative case below asserts 404 rather than 401 or 403. That is the whole point: to a
 * caller without the token, a link that exists and a link that never existed must be
 * indistinguishable, because a 401 confirms the identifier is real and merely inaccessible -
 * which is exactly the signal an enumerating attacker wants.
 */
class ManagementIT extends AbstractIntegrationTest {

    @Autowired
    ObjectMapper json;

    @Test
    @DisplayName("the owner reads the link with the matching token")
    void ownerCanReadTheLink() throws Exception {
        JsonNode created = create("https://shop.example.com/p", "facebook");

        mockMvc.perform(get("/links/" + created.get("id").asText())
                        .header("X-Manage-Token", created.get("manageToken").asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(created.get("code").asText()))
                .andExpect(jsonPath("$.label").value("facebook"))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    @DisplayName("AC-2: a missing, malformed or foreign token answers 404 LINK_NOT_FOUND and reveals nothing")
    void everyOwnershipFailureIs404() throws Exception {
        JsonNode mine = create("https://shop.example.com/mine", "facebook");
        JsonNode someoneElses = create("https://shop.example.com/theirs", "zalo");
        String id = mine.get("id").asText();

        // No header at all. The header is declared optional in the controller precisely so that
        // Spring does not turn this into a 400 before the handler runs.
        assertNotFound(get("/links/" + id));
        assertNotFound(get("/links/" + id).header("X-Manage-Token", ""));
        assertNotFound(get("/links/" + id).header("X-Manage-Token", "not-a-token"));
        assertNotFound(get("/links/" + id)
                .header("X-Manage-Token", someoneElses.get("manageToken").asText()));

        // A malformed id is 404 as well, not 400: the shape of an identifier must not be a
        // signal either.
        assertNotFound(get("/links/not-a-uuid").header("X-Manage-Token", mine.get("manageToken").asText()));
        assertNotFound(get("/links/00000000-0000-0000-0000-000000000000")
                .header("X-Manage-Token", mine.get("manageToken").asText()));

        // The same rule on every management endpoint, not just the read.
        assertNotFound(get("/links/" + id + "/stats"));
        assertNotFound(delete("/links/" + id));
    }

    @Test
    @DisplayName("AC-12: DELETE returns 204, the row survives with is_active false, and the code then answers 410")
    void deleteIsASoftDelete() throws Exception {
        JsonNode created = create("https://shop.example.com/p", "facebook");
        String id = created.get("id").asText();
        String token = created.get("manageToken").asText();

        mockMvc.perform(delete("/links/" + id).header("X-Manage-Token", token))
                .andExpect(status().isNoContent());

        Boolean active = jdbc.queryForObject(
                "SELECT is_active FROM shortlink.link WHERE id = ?::uuid", Boolean.class, id);
        assertThat(active).isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shortlink.link WHERE id = ?::uuid",
                Long.class, id)).isEqualTo(1L);

        mockMvc.perform(get("/r/" + created.get("code").asText()))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("LINK_DISABLED"));
    }

    @Test
    @DisplayName("deleting twice is still 204, because DELETE is idempotent")
    void deleteIsIdempotent() throws Exception {
        JsonNode created = create("https://shop.example.com/p", null);
        String id = created.get("id").asText();
        String token = created.get("manageToken").asText();

        mockMvc.perform(delete("/links/" + id).header("X-Manage-Token", token))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/links/" + id).header("X-Manage-Token", token))
                .andExpect(status().isNoContent());
    }

    private void assertNotFound(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        mockMvc.perform(request)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LINK_NOT_FOUND"));
    }

    private JsonNode create(String url, String label) throws Exception {
        String payload = label == null
                ? json.writeValueAsString(java.util.Map.of("originalUrl", url))
                : json.writeValueAsString(java.util.Map.of("originalUrl", url, "label", label));
        MvcResult result = mockMvc.perform(post("/links")
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }
}

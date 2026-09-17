package com.shortlink.linkapi.web;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shortlink.linkapi.link.CodeGenerator;
import com.shortlink.linkapi.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Sprint 1 task T-08 - collision handling.
 *
 * <p>Collisions cannot be provoked with the real generator: 62^7 is about 3.5 trillion codes.
 * The generator is therefore stubbed to return the same code every time, which makes the second
 * create collide on every attempt and exhausts the retry budget.
 *
 * <p>What is really under test is a rule that is easy to get wrong in the other direction:
 * a collision must NOT become a 409. The caller never chose the code and can do nothing about
 * it, so surfacing it as a client error would ask them to fix something that is not theirs.
 * Exhausting the budget is a server fault and reports as one.
 */
class CodeCollisionIT extends AbstractIntegrationTest {

    @MockitoBean
    CodeGenerator codeGenerator;

    @BeforeEach
    void alwaysGenerateTheSameCode() {
        given(codeGenerator.generate()).willReturn("SAMEDUP");
    }

    @Test
    @DisplayName("the first create succeeds and a permanently colliding generator then yields 500, never 409")
    void exhaustedRetryBudgetIs500() throws Exception {
        mockMvc.perform(create("https://shop.example.com/first"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("SAMEDUP"));

        mockMvc.perform(create("https://shop.example.com/second"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                // The message never leaks a stack trace or the colliding code (IRD-003 section 2).
                .andExpect(jsonPath("$.message").value("Unexpected error"));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder create(String url) {
        return post("/links")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"originalUrl\":\"" + url + "\"}");
    }
}

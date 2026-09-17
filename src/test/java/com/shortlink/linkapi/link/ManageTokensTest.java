package com.shortlink.linkapi.link;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * IRD-001 section 9, unit level: the manage token is never persisted in clear text, and an
 * absent or wrong token is a miss rather than an error.
 */
class ManageTokensTest {

    private final ManageTokens tokens = new ManageTokens();

    @Test
    @DisplayName("a token is 64 hex characters of real randomness")
    void issuesDistinctHexTokens() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1_000; i++) {
            String token = tokens.newToken();
            assertThat(token).hasSize(64).matches("[0-9a-f]{64}");
            seen.add(token);
        }
        assertThat(seen).hasSize(1_000);
    }

    @Test
    @DisplayName("the stored hash is not the token, and fits the CHAR(64) column exactly")
    void hashIsNotTheToken() {
        String token = tokens.newToken();
        String hash = tokens.hash(token);

        assertThat(hash).hasSize(64).matches("[0-9a-f]{64}").isNotEqualTo(token);
        // Deterministic, or a valid token would stop matching after a restart.
        assertThat(tokens.hash(token)).isEqualTo(hash);
    }

    @Test
    @DisplayName("only the matching token matches; a missing or wrong one is a quiet miss")
    void matchesOnlyTheRightToken() {
        String token = tokens.newToken();
        String hash = tokens.hash(token);

        assertThat(tokens.matches(token, hash)).isTrue();
        assertThat(tokens.matches(tokens.newToken(), hash)).isFalse();
        assertThat(tokens.matches("", hash)).isFalse();
        assertThat(tokens.matches(null, hash)).isFalse();
        assertThat(tokens.matches(token, null)).isFalse();
    }

    @Test
    @DisplayName("a hash read back from a padded CHAR(64) column still matches")
    void toleratesColumnPadding() {
        // CHAR(n) in PostgreSQL is blank-padded. If the comparison did not trim, every token
        // would stop working the moment the value came back from the database rather than from
        // memory - a bug that unit tests alone would never see.
        String token = tokens.newToken();
        assertThat(tokens.matches(token, tokens.hash(token) + "  ")).isTrue();
    }
}

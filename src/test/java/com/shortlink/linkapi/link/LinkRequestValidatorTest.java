package com.shortlink.linkapi.link;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shortlink.linkapi.error.ApiException;
import com.shortlink.linkapi.error.ErrorCode;
import com.shortlink.linkapi.support.TestConfig;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** IRD-001 section 8 and section 9, unit level. */
class LinkRequestValidatorTest {

    private final LinkRequestValidator validator = new LinkRequestValidator(TestConfig.properties());
    private final Instant now = Instant.parse("2026-09-16T12:00:00Z");

    @ParameterizedTest
    @ValueSource(strings = {
            "ftp://example.com/file",
            "javascript:alert(1)",
            "data:text/html,<script>alert(1)</script>",
            "file:///etc/passwd",
            "example.com/no-scheme"
    })
    @DisplayName("a URL that is not http or https is rejected")
    void rejectsNonHttpSchemes(String url) {
        assertValidationFailure(() -> validator.validateOriginalUrl(url));
    }

    @Test
    @DisplayName("a URL longer than 2048 characters is rejected")
    void rejectsOverLongUrl() {
        String tooLong = "https://example.com/?q=" + "x".repeat(2100);
        assertValidationFailure(() -> validator.validateOriginalUrl(tooLong));
    }

    @Test
    @DisplayName("a URL pointing at the shortener itself is rejected, so no redirect loop is stored")
    void rejectsSelfReference() {
        assertValidationFailure(() -> validator.validateOriginalUrl("http://localhost:8080/r/abcdefg"));
    }

    @Test
    @DisplayName("a real destination with a long query string is accepted")
    void acceptsRealCampaignUrl() {
        String url = "https://shop.example.com/product/123?utm_source=facebook&utm_campaign=tet2026";
        assertThat(validator.validateOriginalUrl(url)).isEqualTo(url);
    }

    @Test
    @DisplayName("a label longer than 50 characters is rejected, and a blank one becomes null")
    void validatesLabel() {
        assertValidationFailure(() -> validator.validateLabel("x".repeat(51)));
        assertThat(validator.validateLabel("   ")).isNull();
        assertThat(validator.validateLabel(null)).isNull();
        assertThat(validator.validateLabel("  facebook  ")).isEqualTo("facebook");
    }

    @Test
    @DisplayName("an unparseable expiresAt is 400, not 422 - the shape is wrong, not the value")
    void rejectsMalformedExpiresAt() {
        assertValidationFailure(() -> validator.validateExpiresAt("next tuesday", now));
    }

    @Test
    @DisplayName("a past expiresAt yields 422 EXPIRES_IN_PAST, not 400")
    void rejectsPastExpiresAtWith422() {
        assertThatThrownBy(() -> validator.validateExpiresAt("2026-09-15T12:00:00Z", now))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).errorCode())
                .isEqualTo(ErrorCode.EXPIRES_IN_PAST);
    }

    @Test
    @DisplayName("expiresAt is accepted with a zone offset as well as in UTC")
    void acceptsFutureExpiresAtInEitherForm() {
        Instant expected = now.plus(1, ChronoUnit.DAYS);
        assertThat(validator.validateExpiresAt("2026-09-17T12:00:00Z", now)).isEqualTo(expected);
        assertThat(validator.validateExpiresAt("2026-09-17T19:00:00+07:00", now)).isEqualTo(expected);
        assertThat(validator.validateExpiresAt(null, now)).isNull();
    }

    private static void assertValidationFailure(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
    }
}

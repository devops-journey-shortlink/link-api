package com.shortlink.linkapi.support;

import com.shortlink.linkapi.config.AppProperties;
import java.util.List;

/**
 * Hand-built configuration for the unit tests, so a rule can be tested without starting Spring,
 * a container or a database. A unit test that needs an application context is an integration
 * test wearing the wrong label, and it costs seconds instead of milliseconds.
 */
public final class TestConfig {

    private TestConfig() {
    }

    public static AppProperties properties() {
        return properties("http://localhost:8080", 7);
    }

    public static AppProperties properties(String shortDomain, int codeLength) {
        return new AppProperties(
                shortDomain,
                codeLength,
                3,
                "unit-test-salt",
                List.of("http://localhost:3000"),
                "Asia/Ho_Chi_Minh",
                365,
                new AppProperties.Click(2, 1000, 5),
                new AppProperties.Retention(false, 90, "0 30 3 * * *", 5000, 770001L));
    }
}

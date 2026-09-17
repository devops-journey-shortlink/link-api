package com.shortlink.linkapi.support;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base class for every integration test - IRD-001 section 1 requires them to run against a real
 * PostgreSQL rather than a mock or an in-memory substitute.
 *
 * <p>That choice is not pedantry. Half the decisions in IRD-001 are decisions the database
 * enforces and an H2 or a mock would happily let through: the UNIQUE constraint that the
 * collision retry depends on, TIMESTAMPTZ and the AT TIME ZONE conversion the whole reporting
 * feature rests on, the foreign key, and pg_try_advisory_lock. A test suite that passed against
 * H2 would prove nothing about any of them.
 *
 * <p>The container is started once per JVM from a static initialiser rather than through the
 * Testcontainers JUnit extension, because the extension stops a static container after the
 * class that declares it - which would leave every later test class talking to a dead database.
 * Testcontainers own reaper removes it when the JVM exits.
 *
 * <p>Configuration is injected here rather than read from the environment: application.yml
 * deliberately leaves APP_SHORT_DOMAIN and APP_IP_HASH_SALT without defaults, so the tests must
 * supply them exactly as a container would.
 */
@SpringBootTest(properties = {
        "app.short-domain=http://localhost:8080",
        "app.ip-hash-salt=integration-test-salt-not-a-real-one",
        "app.cors-allowed-origins=http://localhost:3000",
        // The retention job is exercised by its own test, never on a schedule during the suite.
        "app.retention.enabled=false"
})
@AutoConfigureMockMvc
public abstract class AbstractIntegrationTest {

    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:15-alpine"));

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JdbcTemplate jdbc;

    /**
     * Both tables are emptied before every test. Shared state between tests is the fastest way
     * to a suite that passes in one order and fails in another.
     */
    @BeforeEach
    void truncateTables() {
        jdbc.execute("TRUNCATE TABLE shortlink.click, shortlink.link");
    }

    /**
     * Inserts a link directly, bypassing the API. Needed for the states the API cannot produce
     * on purpose - an already-expired link, or a row whose manage token hash is known to the
     * test - which sprint-01 T-11 names as the way to test the expiry branch.
     */
    protected UUID seedLink(String code, String url, String label, boolean active,
                            Instant expiresAt, String manageTokenHash) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shortlink.link
                       (id, code, original_url, label, is_active, expires_at, manage_token_hash, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                id, code, url, label, active,
                expiresAt == null ? null : OffsetDateTime.ofInstant(expiresAt, ZoneOffset.UTC),
                manageTokenHash,
                OffsetDateTime.now(ZoneOffset.UTC));
        return id;
    }

    /** Inserts a click at a chosen instant, which is how the day-boundary rule gets tested. */
    protected void seedClick(UUID linkId, Instant clickedAt) {
        jdbc.update("INSERT INTO shortlink.click (link_id, clicked_at) VALUES (?, ?)",
                linkId, OffsetDateTime.ofInstant(clickedAt, ZoneOffset.UTC));
    }

    protected long countClicks(UUID linkId) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM shortlink.click WHERE link_id = ?", Long.class, linkId);
        return count == null ? 0 : count;
    }
}

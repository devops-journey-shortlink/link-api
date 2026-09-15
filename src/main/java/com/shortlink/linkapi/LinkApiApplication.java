package com.shortlink.linkapi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Short Link API.
 *
 * <p>Skeleton only. No endpoint from the IRD-001 section 4 contract is implemented yet —
 * {@code POST /links}, {@code GET /r/{code}} and the management endpoints arrive with
 * Sprint 1 tasks T-07, T-10 and Sprint 2 respectively.
 *
 * <p>What exists today: the service boots, reads every setting from the environment
 * (IRD-001 section 2), connects to PostgreSQL, and reports liveness and readiness on the
 * actuator paths IRD-003 section 3 requires. That is the minimum a container needs in
 * order to be built, health-gated by Compose, and deployed.
 */
@SpringBootApplication
public class LinkApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(LinkApiApplication.class, args);
    }
}

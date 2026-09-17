package com.shortlink.linkapi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Short Link API - the service that owns every table and every business rule in the system
 * (DOP-001, IRD-001).
 *
 * <p>It carries the entire hot path: every short link published to Facebook, Zalo, SMS or a
 * printed QR code resolves here with no frontend hop and no authentication in between. Two
 * constraints follow from that and shape the whole codebase:
 *
 * <ul>
 *   <li><b>The redirect must not depend on anything optional.</b> Analytics is optional. The
 *       redirect is not - see {@code ClickRecorder}.</li>
 *   <li><b>The service must remain stateless.</b> Nothing that matters lives in process memory,
 *       because replicas are killed and rescheduled without warning once this runs on
 *       Kubernetes. The one in-memory structure is the click buffer, and it is drained on
 *       shutdown and replaced by a durable queue in Week 4.</li>
 * </ul>
 *
 * <p>ConfigurationPropertiesScan binds {@code AppProperties} so that a missing or invalid
 * setting fails the context at startup rather than on the first request that needs it.
 * EnableScheduling is required by the retention job in IRD-003 section 9.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class LinkApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(LinkApiApplication.class, args);
    }
}

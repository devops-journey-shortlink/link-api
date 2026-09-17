package com.shortlink.linkapi.config;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * The obligation IRD-002 section 3 places on this service.
 *
 * <p>link-web serves the page from one origin and the browser then calls this service on a
 * different one. That is a cross-origin request, and the browser blocks it unless this service
 * opts in. The allow-list is configuration, never code, so the same image runs in local,
 * staging and production with only APP_CORS_ALLOWED_ORIGINS changing.
 *
 * <p>Applied to /links only. The redirect path is reached by a browser navigation rather than
 * by fetch, so it needs no CORS header, and the fewer endpoints that carry one the smaller the
 * surface.
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private static final Logger log = LoggerFactory.getLogger(CorsConfig.class);

    private final AppProperties properties;

    public CorsConfig(AppProperties properties) {
        this.properties = properties;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        List<String> origins = properties.corsAllowedOrigins() == null
                ? List.of()
                : properties.corsAllowedOrigins().stream()
                        .map(String::trim)
                        .filter(value -> !value.isEmpty())
                        .toList();

        if (origins.isEmpty()) {
            // Not an error: a deployment that never serves the creator UI needs no allow-list.
            // Logged so that a UI failing with a CORS message in the browser console is one
            // grep away from its cause rather than a mystery.
            log.info("APP_CORS_ALLOWED_ORIGINS is empty - no cross-origin caller will be allowed");
            return;
        }

        if (origins.contains("*")) {
            // IRD-002 section 3: permitted in local development only. Loud on purpose, so that
            // a wildcard reaching a deployed environment leaves evidence in the log.
            log.warn("APP_CORS_ALLOWED_ORIGINS contains a wildcard - acceptable locally, never in a deployed environment");
        }

        registry.addMapping("/links/**")
                .allowedOrigins(origins.toArray(String[]::new))
                .allowedMethods("GET", "POST", "DELETE")
                .allowedHeaders("Content-Type", "X-Manage-Token")
                // No cookie and no Authorization header: v1 has no authentication, and allowing
                // credentials would also forbid the wildcard that local development uses.
                .allowCredentials(false);
    }
}

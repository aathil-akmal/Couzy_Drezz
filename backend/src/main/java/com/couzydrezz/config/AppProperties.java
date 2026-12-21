package com.couzydrezz.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Typed application properties. Values come from profile YAML, which in turn
 * reads environment variables; no credential is stored here.
 *
 * @param version application version reported by the health endpoint
 * @param cors    browser origins allowed to call the API directly
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(String version, Cors cors) {

    public record Cors(List<String> allowedOrigins) {
        public Cors {
            allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
        }
    }
}

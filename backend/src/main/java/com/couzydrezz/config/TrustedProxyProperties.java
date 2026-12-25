package com.couzydrezz.config;

import java.util.List;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Reverse proxies whose {@code X-Forwarded-For} header may be trusted when
 * resolving the client IP for throttles and audit rows. Entries are literal IP
 * addresses or CIDR blocks (for example {@code 10.0.0.0/8} or {@code ::1}).
 * The default empty list means only {@code request.getRemoteAddr()} is used.
 *
 * @param trustedProxies trusted proxy IP addresses or CIDR blocks
 */
@ConfigurationProperties(prefix = "app.security")
public record TrustedProxyProperties(List<String> trustedProxies) {

    public TrustedProxyProperties {
        trustedProxies = trustedProxies == null
                ? List.of()
                : trustedProxies.stream()
                        .filter(Objects::nonNull)
                        .map(String::trim)
                        .filter(entry -> !entry.isEmpty())
                        .toList();
    }
}

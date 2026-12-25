package com.couzydrezz.security;

import com.couzydrezz.config.TrustedProxyProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Extracts bounded request metadata for throttles and audit rows. The client IP
 * is the remote address unless that address belongs to a configured trusted
 * proxy; only then is {@code X-Forwarded-For} read, right to left, stopping at
 * the first untrusted hop so clients cannot spoof a left-hand entry.
 */
@Component
public class RequestInfo {

    private static final String FORWARDED_FOR = "X-Forwarded-For";

    private final TrustedProxyMatcher trustedProxies;

    public RequestInfo(TrustedProxyProperties properties) {
        this.trustedProxies = TrustedProxyMatcher.from(properties.trustedProxies());
    }

    public String ip(HttpServletRequest request) {
        String remote = bound(request.getRemoteAddr());
        if (remote == null) {
            return null;
        }
        if (trustedProxies.isEmpty() || !trustedProxies.matches(remote)) {
            return remote;
        }
        List<String> hops = forwardedHops(request);
        String client = remote;
        for (int index = hops.size() - 1; index >= 0; index--) {
            String hop = hops.get(index);
            if (TrustedProxyMatcher.parseLiteral(hop) == null) {
                return bound(client);
            }
            if (!trustedProxies.matches(hop)) {
                return bound(hop);
            }
            client = hop;
        }
        return bound(client);
    }

    public static String userAgent(HttpServletRequest request) {
        String userAgent = request.getHeader("User-Agent");
        if (userAgent == null || userAgent.isBlank()) {
            return null;
        }
        return userAgent.length() > 255 ? userAgent.substring(0, 255) : userAgent;
    }

    private static List<String> forwardedHops(HttpServletRequest request) {
        List<String> hops = new ArrayList<>();
        Enumeration<String> headers = request.getHeaders(FORWARDED_FOR);
        if (headers == null) {
            return hops;
        }
        while (headers.hasMoreElements()) {
            String header = headers.nextElement();
            if (header == null) {
                continue;
            }
            for (String part : header.split(",", -1)) {
                hops.add(part.trim());
            }
        }
        return hops;
    }

    private static String bound(String ip) {
        if (ip == null || ip.isBlank()) {
            return null;
        }
        String trimmed = ip.trim();
        return trimmed.length() > 45 ? trimmed.substring(0, 45) : trimmed;
    }
}

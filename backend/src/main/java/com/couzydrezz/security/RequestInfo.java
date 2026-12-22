package com.couzydrezz.security;

import jakarta.servlet.http.HttpServletRequest;

/** Extracts bounded request metadata for throttles and audit rows. */
public final class RequestInfo {

    private RequestInfo() {}

    public static String ip(HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        if (ip == null || ip.isBlank()) {
            return null;
        }
        return ip.length() > 45 ? ip.substring(0, 45) : ip;
    }

    public static String userAgent(HttpServletRequest request) {
        String userAgent = request.getHeader("User-Agent");
        if (userAgent == null || userAgent.isBlank()) {
            return null;
        }
        return userAgent.length() > 255 ? userAgent.substring(0, 255) : userAgent;
    }
}

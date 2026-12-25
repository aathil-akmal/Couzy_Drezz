package com.couzydrezz.security;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/** Writes RFC 7807 problem+json responses from the security filter chain. */
public final class ProblemResponseWriter {

    private static final String PROBLEM_TYPE_BASE = "https://couzydrezz.example/problems/";
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private ProblemResponseWriter() {}

    public static void write(
            HttpServletResponse response, int status, String code, String title, String detail, String instance)
            throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.setStatus(status);
        response.setContentType("application/problem+json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", PROBLEM_TYPE_BASE + code.toLowerCase(Locale.ROOT).replace('_', '-'));
        body.put("title", title);
        body.put("status", status);
        body.put("detail", detail);
        if (instance != null) {
            body.put("instance", instance);
        }
        body.put("code", code);
        response.getWriter().write(MAPPER.writeValueAsString(body));
    }
}

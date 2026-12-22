package com.couzydrezz.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Shared helpers for HTTP integration tests. */
public final class TestSupport {

    public static final String ALLOWED_ORIGIN = "http://localhost:5173";
    public static final String VALID_PASSWORD = "Password123";
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private TestSupport() {}

    public static String json(Map<String, ?> body) {
        return MAPPER.writeValueAsString(body);
    }

    public static Map<String, Object> body(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int index = 0; index < pairs.length; index += 2) {
            map.put((String) pairs[index], pairs[index + 1]);
        }
        return map;
    }

    public static JsonNode parse(String body) {
        return MAPPER.readTree(body);
    }

    public static JsonNode parse(MvcResult result) throws Exception {
        return MAPPER.readTree(result.getResponse().getContentAsString());
    }

    public static String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@example.com";
    }

    public static MockHttpServletRequestBuilder jsonPost(String path, String json) {
        return post(path).contentType(MediaType.APPLICATION_JSON).content(json);
    }

    public static MockHttpServletRequestBuilder jsonPost(String path, Map<String, ?> body) {
        return jsonPost(path, json(body));
    }

    public static MockHttpServletRequestBuilder trusted(MockHttpServletRequestBuilder builder) {
        return builder.header("Origin", ALLOWED_ORIGIN).header("X-Requested-With", "XMLHttpRequest");
    }

    public static MockHttpServletRequestBuilder withRefreshCookie(MockHttpServletRequestBuilder builder, String value) {
        return builder.cookie(new Cookie("refresh_token", value));
    }

    public static MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder builder, String token) {
        return builder.header("Authorization", "Bearer " + token);
    }

    public static String setCookieHeader(MvcResult result, String namePrefix) {
        return result.getResponse().getHeaders("Set-Cookie").stream()
                .filter(header -> header.startsWith(namePrefix))
                .findFirst()
                .orElse(null);
    }

    public static String refreshCookieHeader(MvcResult result) {
        return setCookieHeader(result, "refresh_token=");
    }

    public static String cookieValue(String setCookieHeader) {
        if (setCookieHeader == null) {
            return null;
        }
        int start = setCookieHeader.indexOf('=');
        int end = setCookieHeader.indexOf(';');
        if (start < 0) {
            return null;
        }
        return end < 0 ? setCookieHeader.substring(start + 1) : setCookieHeader.substring(start + 1, end);
    }

    public static String accessToken(MvcResult result) throws Exception {
        return parse(result).get("accessToken").asString();
    }

    public static CustomerSession registerCustomer(MockMvc mockMvc, String prefix) throws Exception {
        String email = uniqueEmail(prefix);
        MvcResult result = mockMvc.perform(jsonPost(
                        "/api/v1/auth/register",
                        body(
                                "email", email,
                                "password", VALID_PASSWORD,
                                "firstName", "Test",
                                "lastName", "Customer")))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = parse(result);
        return new CustomerSession(
                json.get("user").get("id").asLong(),
                email,
                VALID_PASSWORD,
                json.get("accessToken").asString(),
                cookieValue(refreshCookieHeader(result)));
    }

    public static CustomerSession login(MockMvc mockMvc, String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", email, "password", password)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = parse(result);
        return new CustomerSession(
                json.get("user").get("id").asLong(),
                email,
                password,
                json.get("accessToken").asString(),
                cookieValue(refreshCookieHeader(result)));
    }

    public record CustomerSession(
            long userId, String email, String password, String accessToken, String refreshToken) {}
}

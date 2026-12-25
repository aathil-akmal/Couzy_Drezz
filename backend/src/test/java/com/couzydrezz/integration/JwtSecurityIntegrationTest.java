package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.support.JwtTestTokens;
import com.couzydrezz.support.TestSupport;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class JwtSecurityIntegrationTest extends AbstractMySqlIntegrationTest {

    @Test
    void tampered_payload_wrong_key_and_alg_none_are_all_401_invalid_token() throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "jwt-negatives");
        String validToken = customer.accessToken();

        mockMvc.perform(bearer(get("/api/v1/account/profile"), validToken))
                .andExpect(status().isOk());

        // Tampered payload: swap CUSTOMER for ADMIN without re-signing.
        String payload = JwtTestTokens.decodeBase64Url(JwtTestTokens.payloadOf(validToken));
        String tamperedPayload = JwtTestTokens.encodeJson(payload.replace("CUSTOMER", "ADMIN"));
        assertThat(tamperedPayload).isNotEqualTo(JwtTestTokens.payloadOf(validToken));
        String tampered = JwtTestTokens.tamperPayload(validToken, tamperedPayload);

        String wrongKey = JwtTestTokens.issueWith(
                authProperties,
                JwtTestTokens.ALTERNATE_KEY,
                authProperties.keyId(),
                authProperties.issuer(),
                authProperties.audience(),
                customer.userId(),
                List.of("CUSTOMER"),
                0);

        String wrongKidKey = JwtTestTokens.issueWith(
                authProperties,
                authProperties.signingKey(),
                "unknown-kid",
                authProperties.issuer(),
                authProperties.audience(),
                customer.userId(),
                List.of("ADMIN"),
                0);

        String algNoneHeader = JwtTestTokens.algNoneHeader(authProperties.keyId());
        String algNoneUnsigned = algNoneHeader + "." + JwtTestTokens.payloadOf(validToken) + ".";
        String algNoneSigned = algNoneHeader + "." + JwtTestTokens.payloadOf(validToken) + ".c2lnbmF0dXJl";

        String[] validParts = validToken.split("\\.");
        String missingSignature = validParts[0] + "." + validParts[1];
        String emptySignature = missingSignature + ".";
        String extraSegment = validToken + ".extra";
        String nonBase64Signature = missingSignature + ".@@@";
        String standardBase64Signature = missingSignature + ".ab+cd/ef";

        List<String> rejected = List.of(
                tampered,
                wrongKey,
                wrongKidKey,
                algNoneUnsigned,
                algNoneSigned,
                missingSignature,
                emptySignature,
                extraSegment,
                nonBase64Signature,
                standardBase64Signature,
                "not-a-jwt",
                "a.b",
                "a.b.c",
                "");
        for (String token : rejected) {
            MockHttpServletRequestBuilder request = token.isEmpty()
                    ? get("/api/v1/account/profile").header("Authorization", "Bearer ")
                    : bearer(get("/api/v1/account/profile"), token);
            mockMvc.perform(request)
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
        }

        // Empty and missing bearer credentials are rejected too.
        for (String header : List.of("Bearer", "Bearer ")) {
            mockMvc.perform(get("/api/v1/account/profile").header("Authorization", header))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
        }

        // Non-Bearer authorization schemes are rejected too.
        mockMvc.perform(get("/api/v1/account/profile").header("Authorization", "Basic dXNlcjpwYXNz"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    void wrong_issuer_and_wrong_audience_are_rejected_as_401() throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "jwt-audience");
        String wrongIssuer = JwtTestTokens.issueWith(
                authProperties,
                authProperties.signingKey(),
                authProperties.keyId(),
                "other-issuer",
                authProperties.audience(),
                customer.userId(),
                List.of("CUSTOMER"),
                0);
        String wrongAudience = JwtTestTokens.issueWith(
                authProperties,
                authProperties.signingKey(),
                authProperties.keyId(),
                authProperties.issuer(),
                "other-audience",
                customer.userId(),
                List.of("CUSTOMER"),
                0);

        for (String token : List.of(wrongIssuer, wrongAudience)) {
            mockMvc.perform(bearer(get("/api/v1/account/profile"), token))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
        }
    }

    @Test
    void expired_token_returns_401_token_expired() throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "jwt-expired");
        Clock twentyMinutesAgo = Clock.offset(Clock.systemUTC(), Duration.ofMinutes(-20));
        String expired = JwtTestTokens.issueWithClock(
                authProperties,
                authProperties.signingKey(),
                authProperties.keyId(),
                authProperties.issuer(),
                authProperties.audience(),
                customer.userId(),
                List.of("CUSTOMER"),
                0,
                twentyMinutesAgo);

        mockMvc.perform(bearer(get("/api/v1/account/profile"), expired))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));
    }

    @Test
    void bumped_token_version_fails_after_the_cached_user_state_refreshes() throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "jwt-version");
        long userId = customer.userId();

        // Warm the 60-second cache.
        mockMvc.perform(bearer(get("/api/v1/account/profile"), customer.accessToken()))
                .andExpect(status().isOk());

        jdbcTemplate.update("UPDATE users SET token_version = token_version + 1 WHERE id = ?", userId);

        // Within the cache lifetime the old state is still served.
        mockMvc.perform(bearer(get("/api/v1/account/profile"), customer.accessToken()))
                .andExpect(status().isOk());

        // Once the cache refreshes the bumped ver is rejected.
        userStateCache.clear();
        mockMvc.perform(bearer(get("/api/v1/account/profile"), customer.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    void disabled_account_and_unknown_subject_tokens_are_401_invalid_token_on_account_paths() throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "jwt-disabled");
        mockMvc.perform(bearer(get("/api/v1/account/profile"), customer.accessToken()))
                .andExpect(status().isOk());

        jdbcTemplate.update("UPDATE users SET status = 'DISABLED' WHERE id = ?", customer.userId());
        userStateCache.clear();

        mockMvc.perform(bearer(get("/api/v1/account/profile"), customer.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

        String ghost = JwtTestTokens.issueWith(
                authProperties,
                authProperties.signingKey(),
                authProperties.keyId(),
                authProperties.issuer(),
                authProperties.audience(),
                999_999_999L,
                List.of("CUSTOMER"),
                0);
        mockMvc.perform(bearer(get("/api/v1/account/profile"), ghost))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }
}

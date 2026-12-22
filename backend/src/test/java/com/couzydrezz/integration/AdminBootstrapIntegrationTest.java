package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.VALID_PASSWORD;
import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.body;
import static com.couzydrezz.support.TestSupport.jsonPost;
import static com.couzydrezz.support.TestSupport.parse;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static com.couzydrezz.support.TestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.support.TestSupport;
import com.couzydrezz.user.api.AdminBootstrapOutcome;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class AdminBootstrapIntegrationTest extends AbstractMySqlIntegrationTest {

    @Test
    void bootstrap_creates_a_single_admin_idempotently_and_grants_no_customer_role() throws Exception {
        String email = uniqueEmail("bootstrap-admin");
        String bootstrapPassword = "BootstrapPass321";

        assertThat(adminBootstrapService.bootstrap(email, bootstrapPassword)).isEqualTo(AdminBootstrapOutcome.CREATED);
        assertThat(adminBootstrapService.bootstrap("  " + email.toUpperCase() + " ", "DifferentPass999"))
                .isEqualTo(AdminBootstrapOutcome.ALREADY_ADMIN);
        assertThat(adminBootstrapService.bootstrap(email, bootstrapPassword)).isEqualTo(AdminBootstrapOutcome.ALREADY_ADMIN);

        Integer userRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, email);
        assertThat(userRows).isEqualTo(1);
        long userId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, email);
        List<String> roles = jdbcTemplate.queryForList(
                "SELECT r.name FROM roles r JOIN user_roles ur ON ur.role_id = r.id WHERE ur.user_id = ?",
                String.class,
                userId);
        assertThat(roles).containsExactly("ADMIN");

        // The first bootstrap password stayed in place; the second call did not reset it.
        TestSupport.CustomerSession admin = TestSupport.login(mockMvc, email, bootstrapPassword);
        mockMvc.perform(bearer(get("/api/v1/admin/probe"), admin.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId));
        mockMvc.perform(jsonPost("/api/v1/auth/login", body("email", email, "password", "DifferentPass999")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        // Public registration never grants ADMIN and a second admin creation is idempotent.
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "bootstrap-customer");
        assertThat(customer.accessToken()).isNotBlank();
        mockMvc.perform(bearer(get("/api/v1/admin/probe"), customer.accessToken()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void bootstrap_promotes_an_existing_customer_without_resetting_the_password_or_version() throws Exception {
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "promoted-admin");
        String email = customer.email();
        int versionBefore = jdbcTemplate.queryForObject(
                "SELECT token_version FROM users WHERE id = ?", Integer.class, customer.userId());
        String originalPasswordHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE id = ?", String.class, customer.userId());

        assertThat(adminBootstrapService.bootstrap(email, "UnusedBootstrapPass123"))
                .isEqualTo(AdminBootstrapOutcome.PROMOTED_EXISTING);

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT password_hash FROM users WHERE id = ?", String.class, customer.userId()))
                .isEqualTo(originalPasswordHash);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT token_version FROM users WHERE id = ?", Integer.class, customer.userId()))
                .isEqualTo(versionBefore);

        List<String> roles = jdbcTemplate.queryForList(
                "SELECT r.name FROM roles r JOIN user_roles ur ON ur.role_id = r.id WHERE ur.user_id = ? "
                        + "ORDER BY r.name",
                String.class,
                customer.userId());
        assertThat(roles).containsExactly("ADMIN", "CUSTOMER");

        // The existing access token still carries the roles frozen at issue time.
        mockMvc.perform(bearer(get("/api/v1/account/probe/admin-only"), customer.accessToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // The original password still works, and the next login picks up the ADMIN role.
        mockMvc.perform(jsonPost("/api/v1/auth/login", body("email", email, "password", "UnusedBootstrapPass123")))
                .andExpect(status().isUnauthorized());
        MvcResult relogin = mockMvc.perform(jsonPost(
                        "/api/v1/auth/login", body("email", email, "password", VALID_PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(parse(relogin).get("user").get("roles").toString()).contains("ADMIN").contains("CUSTOMER");
        String newAccessToken = parse(relogin).get("accessToken").asString();
        mockMvc.perform(bearer(get("/api/v1/account/probe/admin-only"), newAccessToken))
                .andExpect(status().isOk());
        mockMvc.perform(bearer(get("/api/v1/admin/probe"), newAccessToken))
                .andExpect(status().isOk());
    }

    @Test
    void disabled_admin_gets_403_account_disabled_on_admin_paths_and_401_elsewhere() throws Exception {
        String email = uniqueEmail("disabled-admin");
        adminBootstrapService.bootstrap(email, VALID_PASSWORD);
        TestSupport.CustomerSession admin = TestSupport.login(mockMvc, email, VALID_PASSWORD);

        // Warm the user-state cache and prove the admin route works before disabling.
        mockMvc.perform(bearer(get("/api/v1/admin/probe"), admin.accessToken()))
                .andExpect(status().isOk());

        jdbcTemplate.update("UPDATE users SET status = 'DISABLED' WHERE id = ?", admin.userId());
        userStateCache.clear();

        mockMvc.perform(bearer(get("/api/v1/admin/probe"), admin.accessToken()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));

        mockMvc.perform(bearer(get("/api/v1/account/probe/admin-only"), admin.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

        mockMvc.perform(post("/api/v1/auth/refresh"))
                .andExpect(status().isForbidden());

        // Login still returns ACCOUNT_DISABLED only after the correct password.
        mockMvc.perform(jsonPost("/api/v1/auth/login", body("email", email, "password", "WrongPass123")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        mockMvc.perform(jsonPost("/api/v1/auth/login", body("email", email, "password", VALID_PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    }
}

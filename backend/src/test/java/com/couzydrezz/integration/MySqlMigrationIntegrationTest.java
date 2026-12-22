package com.couzydrezz.integration;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Starts MySQL 8 in Testcontainers, lets Flyway migrate from an empty schema as
 * the migration user, proves the context starts with ddl-auto=validate, and
 * checks the Phase 1 identity tables and seeded roles exist.
 */
@Testcontainers(disabledWithoutDocker = true)
class MySqlMigrationIntegrationTest extends AbstractMySqlIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Environment environment;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void flyway_v1_to_v3_are_applied_and_hibernate_validates_the_schema() {
        assertThat(entityManagerFactory).isNotNull();
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");

        Integer appliedBaseline = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '1' AND success = TRUE",
                Integer.class);
        assertThat(appliedBaseline).isEqualTo(1);

        List<String> appliedVersions = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success = TRUE AND version IS NOT NULL ORDER BY installed_rank",
                String.class);
        assertThat(appliedVersions).contains("1", "2", "3");

        Integer failedMigrations = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = FALSE",
                Integer.class);
        assertThat(failedMigrations).isZero();

        List<String> tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE() ORDER BY table_name",
                String.class);
        assertThat(tables).contains(
                "roles",
                "users",
                "user_roles",
                "refresh_tokens",
                "password_reset_tokens",
                "security_audit_log",
                "notification_outbox");

        List<String> roleNames = jdbcTemplate.queryForList(
                "SELECT name FROM roles ORDER BY name", String.class);
        assertThat(roleNames).containsExactly("ADMIN", "CUSTOMER");
    }
}

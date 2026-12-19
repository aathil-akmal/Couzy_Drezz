package com.couzydrezz.integration;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Starts MySQL 8 in Testcontainers, lets Flyway migrate from an empty schema as
 * the migration user, and proves the context starts with ddl-auto=validate.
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
    void flyway_v1_baseline_is_applied_and_hibernate_validates_the_schema() {
        assertThat(entityManagerFactory).isNotNull();
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");

        Integer appliedBaseline = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '1' AND success = TRUE",
                Integer.class);
        assertThat(appliedBaseline).isEqualTo(1);

        Integer failedMigrations = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = FALSE",
                Integer.class);
        assertThat(failedMigrations).isZero();

        // Phase 0 has no business tables: only Flyway's history table exists.
        Integer tableCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE()",
                Integer.class);
        assertThat(tableCount).isEqualTo(1);
    }
}

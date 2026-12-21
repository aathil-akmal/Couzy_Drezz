package com.couzydrezz.integration;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.mysql.MySQLContainer;

/**
 * Shared MySQL 8 Testcontainers setup. The container is migrated by Flyway as
 * the migration user, then the application context starts with
 * {@code ddl-auto=validate} (test profile).
 *
 * <p>Started lazily once and left to Testcontainers' Ryuk reaper at JVM exit so
 * every test class and cached Spring context shares the same running database.
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class AbstractMySqlIntegrationTest {

    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.0")
            .withDatabaseName("couzy_drezz")
            .withUsername("couzy_test")
            .withPassword("couzy_test_password");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        if (!MYSQL.isRunning()) {
            MYSQL.start();
        }
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.flyway.url", MYSQL::getJdbcUrl);
        registry.add("spring.flyway.user", MYSQL::getUsername);
        registry.add("spring.flyway.password", MYSQL::getPassword);
    }
}

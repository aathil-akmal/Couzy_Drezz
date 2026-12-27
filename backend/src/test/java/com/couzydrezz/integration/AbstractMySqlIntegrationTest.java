package com.couzydrezz.integration;

import com.couzydrezz.admin.AdminBootstrapService;
import com.couzydrezz.auth.service.LoginThrottle;
import com.couzydrezz.auth.service.ResetRateLimiter;
import com.couzydrezz.config.AuthProperties;
import com.couzydrezz.notification.CapturingNotificationConfig;
import com.couzydrezz.notification.CapturingNotificationSender;
import com.couzydrezz.probe.AccountMethodSecurityProbeController;
import com.couzydrezz.probe.AdminProbeController;
import com.couzydrezz.user.service.CachedUserStateLookup;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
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
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({CapturingNotificationConfig.class, AdminProbeController.class, AccountMethodSecurityProbeController.class})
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
        registry.add("spring.jpa.properties.hibernate.generate_statistics", () -> "true");
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected CapturingNotificationSender notificationSender;

    @Autowired
    protected LoginThrottle loginThrottle;

    @Autowired
    protected ResetRateLimiter resetRateLimiter;

    @Autowired
    protected CachedUserStateLookup userStateCache;

    @Autowired
    protected AdminBootstrapService adminBootstrapService;

    @Autowired
    protected AuthProperties authProperties;

    @BeforeEach
    void resetInMemoryAuthState() {
        loginThrottle.clear();
        resetRateLimiter.clear();
        notificationSender.clear();
        userStateCache.clear();
    }
}

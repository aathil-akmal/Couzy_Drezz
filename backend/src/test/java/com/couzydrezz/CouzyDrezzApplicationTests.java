package com.couzydrezz;

import static org.assertj.core.api.Assertions.assertThat;

import com.couzydrezz.common.health.HealthController;
import com.couzydrezz.integration.AbstractMySqlIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
class CouzyDrezzApplicationTests extends AbstractMySqlIntegrationTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    void contextLoadsAgainstMigratedMySql() {
        assertThat(applicationContext).isNotNull();
        assertThat(applicationContext.getBean(HealthController.class)).isNotNull();
    }
}

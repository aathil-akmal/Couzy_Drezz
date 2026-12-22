package com.couzydrezz.notification;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class CapturingNotificationConfig {

    @Bean
    @Primary
    CapturingNotificationSender capturingNotificationSender() {
        return new CapturingNotificationSender();
    }
}

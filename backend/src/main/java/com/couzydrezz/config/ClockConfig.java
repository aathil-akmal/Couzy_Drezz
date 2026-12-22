package com.couzydrezz.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Single injectable UTC clock so token, throttle and cache expiry are testable. */
@Configuration
public class ClockConfig {

    @Bean
    Clock utcClock() {
        return Clock.systemUTC();
    }
}

package com.couzydrezz.common.health;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.config.AppProperties;
import com.couzydrezz.config.AuthProperties;
import com.couzydrezz.config.SecurityConfig;
import com.couzydrezz.security.JwtAuthenticationFilter;
import com.couzydrezz.security.JwtService;
import com.couzydrezz.user.api.UserStateLookup;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
        controllers = HealthController.class,
        excludeAutoConfiguration = UserDetailsServiceAutoConfiguration.class)
@AutoConfigureMockMvc
@Import({
    SecurityConfig.class,
    JwtService.class,
    JwtAuthenticationFilter.class,
    HealthEndpointTest.PropertiesConfig.class
})
class HealthEndpointTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void health_endpoint_is_public_and_returns_status_and_version() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.version").value("0.1.0-test"));
    }

    @Test
    void anonymous_requests_to_everything_else_are_401_problem_json() throws Exception {
        mockMvc.perform(get("/api/v1/anything-else"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/api/v1/health"))
                .andExpect(status().isUnauthorized());
    }

    @TestConfiguration
    static class PropertiesConfig {

        @Bean
        AppProperties appProperties() {
            return new AppProperties(
                    "0.1.0-test",
                    new AppProperties.Cors(List.of("http://localhost:5173")));
        }

        @Bean
        AuthProperties authProperties() {
            return new AuthProperties(
                    "couzy-drezz-api",
                    "couzy-drezz-web",
                    "slice-test-signing-key-with-at-least-32-bytes",
                    "slice-key",
                    "",
                    "",
                    Duration.ofMinutes(15),
                    Duration.ofDays(14),
                    Duration.ofMinutes(30),
                    Duration.ofSeconds(60),
                    false,
                    4,
                    5,
                    Duration.ofMinutes(15),
                    3,
                    10,
                    Duration.ofHours(1),
                    "http://localhost:5173");
        }

        @Bean
        Clock clock() {
            return Clock.systemUTC();
        }

        @Bean
        UserStateLookup userStateLookup() {
            return userId -> Optional.empty();
        }
    }
}

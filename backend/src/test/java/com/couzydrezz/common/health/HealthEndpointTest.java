package com.couzydrezz.common.health;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.config.AppProperties;
import com.couzydrezz.config.SecurityConfig;
import java.util.List;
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
@Import({SecurityConfig.class, HealthEndpointTest.PropertiesConfig.class})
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
    void every_other_request_is_denied_by_default() throws Exception {
        mockMvc.perform(get("/api/v1/anything-else"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/health"))
                .andExpect(status().isForbidden());
    }

    @TestConfiguration
    static class PropertiesConfig {

        @Bean
        AppProperties appProperties() {
            return new AppProperties(
                    "0.1.0-test",
                    new AppProperties.Cors(List.of("http://localhost:5173")));
        }
    }
}

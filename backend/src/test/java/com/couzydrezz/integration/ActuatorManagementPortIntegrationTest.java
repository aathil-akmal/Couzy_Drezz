package com.couzydrezz.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Actuator health is reachable on the localhost-only management port while the
 * main application port keeps its deny-by-default rule for {@code /actuator}.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
@ActiveProfiles("test")
class ActuatorManagementPortIntegrationTest extends AbstractMySqlIntegrationTest {

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @LocalServerPort
    private int serverPort;

    @LocalManagementPort
    private int managementPort;

    @Test
    void actuatorHealthIsPublicOnManagementPortAndDeniedOnApplicationPort() throws Exception {
        HttpResponse<String> managementHealth = get(managementPort, "/actuator/health");
        assertThat(managementHealth.statusCode()).isEqualTo(200);
        assertThat(managementHealth.body()).contains("\"status\":\"UP\"");

        HttpResponse<String> mainPortActuatorHealth = get(serverPort, "/actuator/health");
        assertThat(mainPortActuatorHealth.statusCode()).isEqualTo(401);
        assertThat(mainPortActuatorHealth.headers().firstValue("Content-Type"))
                .hasValueSatisfying(value -> assertThat(value).startsWith("application/problem+json"));

        HttpResponse<String> mainPortActuatorRoot = get(serverPort, "/actuator");
        assertThat(mainPortActuatorRoot.statusCode()).isEqualTo(401);

        HttpResponse<String> mainPortApiHealth = get(serverPort, "/api/v1/health");
        assertThat(mainPortApiHealth.statusCode()).isEqualTo(200);
        assertThat(mainPortApiHealth.body()).contains("\"status\":\"UP\"");
    }

    private HttpResponse<String> get(int port, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }
}

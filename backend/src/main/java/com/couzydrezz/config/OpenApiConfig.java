package com.couzydrezz.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** OpenAPI metadata for the committed API contract (Section 12.10). */
@Configuration
public class OpenApiConfig {

    public static final String BEARER_AUTH = "bearerAuth";
    public static final String REFRESH_COOKIE = "refreshCookie";

    @Bean
    OpenAPI couzyDrezzOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Couzy Drezz API")
                        .version("v1")
                        .description("Phase 1 identity and access endpoints. Access tokens are sent as "
                                + "Authorization: Bearer; the refresh token lives only in the HttpOnly "
                                + "refresh_token cookie scoped to /api/v1/auth and is rotated on every use."))
                .servers(List.of(new Server().url("http://localhost:8080").description("Local development")))
                .components(new Components()
                        .addSecuritySchemes(
                                BEARER_AUTH,
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                                        .description("15-minute HS256 access token"))
                        .addSecuritySchemes(
                                REFRESH_COOKIE,
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.APIKEY)
                                        .in(SecurityScheme.In.COOKIE)
                                        .name("refresh_token")
                                        .description("Opaque 14-day refresh token; HttpOnly, SameSite=Lax, "
                                                + "Path=/api/v1/auth, Secure outside local development. "
                                                + "Refresh/logout also require X-Requested-With and an "
                                                + "allowlisted Origin.")));
    }
}

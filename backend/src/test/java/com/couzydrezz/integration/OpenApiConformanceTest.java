package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.VALID_PASSWORD;
import static com.couzydrezz.support.TestSupport.body;
import static com.couzydrezz.support.TestSupport.jsonPost;
import static com.couzydrezz.support.TestSupport.parse;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static com.couzydrezz.support.TestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.support.TestSupport;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Contract checks for the committed OpenAPI document (Section 12.10). Every
 * production controller route must exist in the committed document, and the
 * document must never expose refresh tokens or password hashes.
 */
class OpenApiConformanceTest extends AbstractMySqlIntegrationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    private static JsonNode loadDocument() throws IOException {
        Path path = Path.of("..", "docs", "openapi", "couzy-drezz-openapi.json");
        if (!Files.exists(path)) {
            path = Path.of("docs", "openapi", "couzy-drezz-openapi.json");
        }
        assertThat(path).as("Committed OpenAPI document must exist").exists();
        return MAPPER.readTree(Files.readString(path, StandardCharsets.UTF_8));
    }

    @Test
    void every_production_controller_route_is_present_in_the_committed_document() throws Exception {
        JsonNode document = loadDocument();
        JsonNode paths = document.get("paths");
        assertThat(paths).isNotNull();

        Set<String> documented = new TreeSet<>();
        paths.properties().forEach(pathEntry -> pathEntry.getValue().properties().forEach(methodEntry -> {
            documented.add(methodEntry.getKey().toUpperCase() + " " + pathEntry.getKey());
        }));

        Set<String> production = new TreeSet<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            Class<?> beanType = entry.getValue().getBeanType();
            if (!beanType.getName().startsWith("com.couzydrezz.")
                    || beanType.getName().startsWith("com.couzydrezz.probe.")) {
                continue;
            }
            RequestMappingInfo info = entry.getKey();
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            for (String pattern : info.getPatternValues()) {
                if (methods.isEmpty()) {
                    production.add("ANY " + pattern);
                } else {
                    for (RequestMethod method : methods) {
                        production.add(method.name() + " " + pattern);
                    }
                }
            }
        }

        assertThat(production)
                .as("Every production controller route must be documented in the committed OpenAPI document")
                .isNotEmpty()
                .isSubsetOf(documented);
        assertThat(documented)
                .as("The committed Phase 1 document should not contain undocumented future routes")
                .containsExactlyInAnyOrderElementsOf(production);
    }

    @Test
    void documented_statuses_match_the_phase_1_contract() throws Exception {
        JsonNode paths = loadDocument().get("paths");

        assertStatuses(paths, "/api/v1/health", "get", "200");
        assertStatuses(paths, "/api/v1/auth/register", "post", "201", "400", "409");
        assertStatuses(paths, "/api/v1/auth/login", "post", "200", "400", "401", "403", "429");
        assertStatuses(paths, "/api/v1/auth/refresh", "post", "200", "401", "403");
        assertStatuses(paths, "/api/v1/auth/logout", "post", "204", "403");
        assertStatuses(paths, "/api/v1/auth/password/forgot", "post", "202", "400", "429");
        assertStatuses(paths, "/api/v1/auth/password/reset", "post", "204", "400");
        assertStatuses(paths, "/api/v1/account/profile", "get", "200", "401");
        assertStatuses(paths, "/api/v1/account/profile", "patch", "200", "400", "401");
        assertStatuses(paths, "/api/v1/account/profile/password", "put", "200", "400", "401");

        assertThat(paths.get("/api/v1/auth/refresh").get("post").get("security").toString())
                .contains("refreshCookie");
        assertThat(paths.get("/api/v1/account/profile").get("get").get("security").toString())
                .contains("bearerAuth");
        assertThat(paths.get("/api/v1/account/profile/password").get("put").get("security").toString())
                .contains("bearerAuth");
    }

    private static void assertStatuses(JsonNode paths, String path, String method, String... expected) {
        JsonNode responses = paths.get(path).get(method).get("responses");
        Set<String> keys = new LinkedHashSet<>();
        responses.properties().forEach(entry -> keys.add(entry.getKey()));
        assertThat(keys).as(method.toUpperCase() + " " + path + " documented statuses").containsExactlyInAnyOrder(expected);
    }

    @Test
    void response_schemas_never_expose_refresh_tokens_or_password_hashes() throws Exception {
        JsonNode document = loadDocument();
        JsonNode schemas = document.get("components").get("schemas");

        for (String name : new String[] {"AuthResponse", "AuthUser", "ProfileResponse"}) {
            JsonNode properties = schemas.get(name).get("properties");
            assertThat(properties).as(name + " must be documented").isNotNull();
            Set<String> fieldNames = new LinkedHashSet<>();
            properties.properties().forEach(entry -> fieldNames.add(entry.getKey()));
            assertThat(fieldNames)
                    .as(name + " must not expose credentials")
                    .doesNotContain("refreshToken", "refresh_token", "password", "passwordHash", "password_hash");
        }
        assertThat(schemas.get("AuthResponse").get("properties").has("accessToken")).isTrue();
        assertThat(schemas.get("AuthResponse").get("properties").has("expiresIn")).isTrue();
        assertThat(schemas.get("AuthResponse").get("properties").has("user")).isTrue();
        assertThat(schemas.get("AuthUser").get("properties").has("roles")).isTrue();
        assertThat(schemas.get("ProfileResponse").get("properties").has("createdAt")).isTrue();

        String schemasJson = schemas.toString();
        assertThat(schemasJson).doesNotContain("refreshToken").doesNotContain("passwordHash");

        JsonNode securitySchemes = document.get("components").get("securitySchemes");
        assertThat(securitySchemes.get("bearerAuth").get("scheme").asString()).isEqualTo("bearer");
        assertThat(securitySchemes.get("refreshCookie").get("in").asString()).isEqualTo("cookie");
        assertThat(securitySchemes.get("refreshCookie").get("name").asString()).isEqualTo("refresh_token");
    }

    @Test
    void actual_auth_profile_and_problem_responses_match_documented_shapes() throws Exception {
        JsonNode schemas = loadDocument().get("components").get("schemas");
        String email = uniqueEmail("openapi");
        MvcResult registered = mockMvc.perform(jsonPost(
                        "/api/v1/auth/register",
                        body(
                                "email", email,
                                "password", VALID_PASSWORD,
                                "firstName", "Contract",
                                "lastName", "Check")))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode auth = parse(registered);
        assertThat(fieldNames(auth))
                .containsExactlyInAnyOrderElementsOf(fieldNames(schemas.get("AuthResponse").get("properties")));
        assertThat(fieldNames(auth.get("user")))
                .containsExactlyInAnyOrderElementsOf(fieldNames(schemas.get("AuthUser").get("properties")));

        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "openapi-profile");
        MvcResult profile = mockMvc.perform(TestSupport.bearer(get("/api/v1/account/profile"), customer.accessToken()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode profileJson = parse(profile);
        assertThat(fieldNames(profileJson))
                .containsExactlyInAnyOrderElementsOf(fieldNames(schemas.get("ProfileResponse").get("properties")));

        MvcResult problem = mockMvc.perform(get("/api/v1/account/profile"))
                .andExpect(status().isUnauthorized())
                .andReturn();
        JsonNode problemJson = parse(problem);
        JsonNode problemFields = schemas.get("Problem").get("properties");
        for (String requiredField : new String[] {"type", "title", "status", "detail", "instance", "code"}) {
            assertThat(problemJson.has(requiredField))
                    .as("Problem response must include " + requiredField)
                    .isTrue();
            assertThat(problemFields.has(requiredField))
                    .as("Problem schema must document " + requiredField)
                    .isTrue();
        }
        assertThat(problemJson.get("code").asString()).isEqualTo("INVALID_TOKEN");
    }

    private static Set<String> fieldNames(JsonNode object) {
        Set<String> names = new LinkedHashSet<>();
        object.properties().forEach(entry -> names.add(entry.getKey()));
        return names;
    }
}

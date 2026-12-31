package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.VALID_PASSWORD;
import static com.couzydrezz.support.TestSupport.body;
import static com.couzydrezz.support.TestSupport.parse;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static com.couzydrezz.support.TestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.support.TestSupport;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;

/**
 * Data-driven authorization matrix (Section 12.6, Section 8.6). Every mapped
 * controller route must have a case below; adding a route without a matrix
 * entry fails {@link #every_controller_route_has_a_matrix_case()}.
 */
class AuthorizationMatrixIntegrationTest extends AbstractMySqlIntegrationTest {

    private record Expected(int status, String code) {}

    private record MatrixCase(
            String method,
            String pattern,
            String path,
            Expected guest,
            Expected customer,
            Expected admin,
            boolean jsonBody) {
        MatrixCase(String method, String path, Expected guest, Expected customer, Expected admin, boolean jsonBody) {
            this(method, path, path, guest, customer, admin, jsonBody);
        }
    }

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    private final Map<String, MatrixCase> mappedCases = new LinkedHashMap<>();
    private final Map<String, MatrixCase> patternProbeCases = new LinkedHashMap<>();

    private void initCases() {
        mappedCases.clear();
        patternProbeCases.clear();

        Expected ok = new Expected(200, null);
        Expected badRequest = new Expected(400, "VALIDATION_FAILED");
        Expected unauthorized = new Expected(401, "INVALID_TOKEN");
        Expected forbidden = new Expected(403, "FORBIDDEN");
        Expected notFound = new Expected(404, "RESOURCE_NOT_FOUND");

        addMapped(new MatrixCase("GET", "/api/v1/health", ok, ok, ok, false));
        addMapped(new MatrixCase("GET", "/api/v1/payments/config", ok, ok, ok, false));
        // Public auth endpoints reached with an empty JSON body fail validation before any auth work.
        addMapped(new MatrixCase("POST", "/api/v1/auth/register", badRequest, badRequest, badRequest, true));
        addMapped(new MatrixCase("POST", "/api/v1/auth/login", badRequest, badRequest, badRequest, true));
        // Without the required X-Requested-With header and allowlisted Origin the cookie-bearing endpoints refuse.
        addMapped(new MatrixCase("POST", "/api/v1/auth/refresh", forbidden, forbidden, forbidden, false));
        addMapped(new MatrixCase("POST", "/api/v1/auth/logout", forbidden, forbidden, forbidden, false));
        addMapped(new MatrixCase("POST", "/api/v1/auth/password/forgot", badRequest, badRequest, badRequest, true));
        addMapped(new MatrixCase("POST", "/api/v1/auth/password/reset", badRequest, badRequest, badRequest, true));

        addMapped(new MatrixCase("GET", "/api/v1/account/profile", unauthorized, ok, ok, false));
        addMapped(new MatrixCase("PATCH", "/api/v1/account/profile", unauthorized, ok, ok, true));
        addMapped(new MatrixCase(
                "PUT", "/api/v1/account/profile/password", unauthorized, badRequest, badRequest, true));

        // Test-scoped probes proving @PreAuthorize (both under /admin/** and inside /account/**).
        addMapped(new MatrixCase("GET", "/api/v1/admin/probe", unauthorized, forbidden, ok, false));
        addMapped(new MatrixCase("GET", "/api/v1/account/probe/admin-only", unauthorized, forbidden, ok, false));

        // Phase 2 public catalog and media routes.
        Expected productNotFound = new Expected(404, "PRODUCT_NOT_FOUND");
        addMapped(new MatrixCase("GET", "/api/v1/categories", ok, ok, ok, false));
        addMapped(new MatrixCase(
                "GET", "/api/v1/categories/{slug}", "/api/v1/categories/men", ok, ok, ok, false));
        addMapped(new MatrixCase("GET", "/api/v1/catalog/filters", ok, ok, ok, false));
        addMapped(new MatrixCase("GET", "/api/v1/products", ok, ok, ok, false));
        addMapped(new MatrixCase(
                "GET", "/api/v1/products/{slug}", "/api/v1/products/sample-slug",
                productNotFound, productNotFound, productNotFound, false));
        addMapped(new MatrixCase(
                "GET", "/api/v1/media/{folder}/{productId}/{filename}", "/api/v1/media/products/1/missing.jpg",
                notFound, notFound, notFound, false));

        // Phase 2 admin categories, colors, sizes (Section 7.10).
        addMapped(new MatrixCase("GET", "/api/v1/admin/categories", unauthorized, forbidden, ok, false));
        addMapped(new MatrixCase("POST", "/api/v1/admin/categories", unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase("PUT", "/api/v1/admin/categories/{id}", "/api/v1/admin/categories/1",
                unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase("DELETE", "/api/v1/admin/categories/{id}", "/api/v1/admin/categories/999",
                unauthorized, forbidden, notFound, false));
        addMapped(new MatrixCase("GET", "/api/v1/admin/colors", unauthorized, forbidden, ok, false));
        addMapped(new MatrixCase("POST", "/api/v1/admin/colors", unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase("PUT", "/api/v1/admin/colors/{id}", "/api/v1/admin/colors/999",
                unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase("DELETE", "/api/v1/admin/colors/{id}", "/api/v1/admin/colors/999",
                unauthorized, forbidden, notFound, false));
        addMapped(new MatrixCase("GET", "/api/v1/admin/sizes", unauthorized, forbidden, ok, false));
        addMapped(new MatrixCase("POST", "/api/v1/admin/sizes", unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase("PUT", "/api/v1/admin/sizes/{id}", "/api/v1/admin/sizes/999",
                unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase("DELETE", "/api/v1/admin/sizes/{id}", "/api/v1/admin/sizes/999",
                unauthorized, forbidden, notFound, false));

        // Phase 2 admin products, colours, variants and images (Section 7.11).
        addMapped(new MatrixCase("GET", "/api/v1/admin/products", unauthorized, forbidden, ok, false));
        addMapped(new MatrixCase("POST", "/api/v1/admin/products", unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase("GET", "/api/v1/admin/products/{id}", "/api/v1/admin/products/999999",
                unauthorized, forbidden, notFound, false));
        addMapped(new MatrixCase("PUT", "/api/v1/admin/products/{id}", "/api/v1/admin/products/999999",
                unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase("DELETE", "/api/v1/admin/products/{id}", "/api/v1/admin/products/999999",
                unauthorized, forbidden, notFound, false));
        addMapped(new MatrixCase("POST", "/api/v1/admin/products/{id}/colors", "/api/v1/admin/products/999999/colors",
                unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase(
                "PUT", "/api/v1/admin/products/{id}/colors/{productColorId}",
                "/api/v1/admin/products/999999/colors/999999", unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase(
                "DELETE", "/api/v1/admin/products/{id}/colors/{productColorId}",
                "/api/v1/admin/products/999999/colors/999999", unauthorized, forbidden, notFound, false));
        addMapped(new MatrixCase(
                "POST", "/api/v1/admin/products/{id}/variants", "/api/v1/admin/products/999999/variants",
                unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase(
                "PUT", "/api/v1/admin/products/{id}/variants/{variantId}",
                "/api/v1/admin/products/999999/variants/999999", unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase(
                "DELETE", "/api/v1/admin/products/{id}/variants/{variantId}",
                "/api/v1/admin/products/999999/variants/999999", unauthorized, forbidden, notFound, false));
        Expected unsupportedMedia = new Expected(415, "UNSUPPORTED_MEDIA_TYPE");
        addMapped(new MatrixCase(
                "POST", "/api/v1/admin/products/{id}/images", "/api/v1/admin/products/999999/images",
                unauthorized, forbidden, unsupportedMedia, true));
        addMapped(new MatrixCase(
                "PUT", "/api/v1/admin/products/{id}/images/{imageId}",
                "/api/v1/admin/products/999999/images/999999", unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase(
                "DELETE", "/api/v1/admin/products/{id}/images/{imageId}",
                "/api/v1/admin/products/999999/images/999999", unauthorized, forbidden, notFound, false));

        // Phase 2 admin inventory (Section 7.12).
        addMapped(new MatrixCase("GET", "/api/v1/admin/inventory", unauthorized, forbidden, ok, false));
        addMapped(new MatrixCase("POST", "/api/v1/admin/inventory/adjustments",
                unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase("GET", "/api/v1/admin/inventory/{variantId}/movements",
                "/api/v1/admin/inventory/999999/movements", unauthorized, forbidden, notFound, false));

        // Phase 3 addresses, cart, checkout, orders, admin orders and payments (Sections 7.3-7.14).
        Expected noContent = new Expected(204, null);
        addMapped(new MatrixCase("GET", "/api/v1/account/addresses", unauthorized, ok, ok, false));
        addMapped(new MatrixCase("POST", "/api/v1/account/addresses", unauthorized, badRequest, badRequest, true));
        addMapped(new MatrixCase("GET", "/api/v1/account/addresses/{id}", "/api/v1/account/addresses/999",
                unauthorized, notFound, notFound, false));
        addMapped(new MatrixCase("PUT", "/api/v1/account/addresses/{id}", "/api/v1/account/addresses/999",
                unauthorized, badRequest, badRequest, true));
        addMapped(new MatrixCase("DELETE", "/api/v1/account/addresses/{id}", "/api/v1/account/addresses/999",
                unauthorized, notFound, notFound, false));
        addMapped(new MatrixCase("POST", "/api/v1/account/addresses/{id}/set-default",
                "/api/v1/account/addresses/999/set-default", unauthorized, badRequest, badRequest, true));

        addMapped(new MatrixCase("GET", "/api/v1/cart", unauthorized, ok, ok, false));
        addMapped(new MatrixCase("POST", "/api/v1/cart/items", unauthorized, badRequest, badRequest, true));
        addMapped(new MatrixCase("PATCH", "/api/v1/cart/items/{variantId}", "/api/v1/cart/items/999999",
                unauthorized, badRequest, badRequest, true));
        addMapped(new MatrixCase("DELETE", "/api/v1/cart/items/{variantId}", "/api/v1/cart/items/999999",
                unauthorized, notFound, notFound, false));
        addMapped(new MatrixCase("DELETE", "/api/v1/cart", unauthorized, noContent, noContent, false));

        addMapped(new MatrixCase("POST", "/api/v1/checkout/preview", unauthorized, badRequest, badRequest, true));

        addMapped(new MatrixCase("POST", "/api/v1/account/orders", unauthorized, badRequest, badRequest, true));
        addMapped(new MatrixCase("GET", "/api/v1/account/orders", unauthorized, ok, ok, false));
        addMapped(new MatrixCase("GET", "/api/v1/account/orders/{orderNumber}", "/api/v1/account/orders/CD-NOPE",
                unauthorized, notFound, notFound, false));
        addMapped(new MatrixCase("POST", "/api/v1/account/orders/{orderNumber}/payments",
                "/api/v1/account/orders/CD-NOPE/payments", unauthorized, badRequest, badRequest, false));
        addMapped(new MatrixCase("POST", "/api/v1/account/orders/{orderNumber}/cancel",
                "/api/v1/account/orders/CD-NOPE/cancel", unauthorized, notFound, notFound, false));

        addMapped(new MatrixCase("GET", "/api/v1/admin/orders", unauthorized, forbidden, ok, false));
        addMapped(new MatrixCase("GET", "/api/v1/admin/orders/{orderNumber}", "/api/v1/admin/orders/CD-NOPE",
                unauthorized, forbidden, notFound, false));

        // Phase 4A Admin fulfilment (Section 7.14).
        addMapped(new MatrixCase(
                "POST", "/api/v1/admin/orders/{orderNumber}/ship", "/api/v1/admin/orders/CD-NOPE/ship",
                unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase(
                "POST", "/api/v1/admin/orders/{orderNumber}/deliver", "/api/v1/admin/orders/CD-NOPE/deliver",
                unauthorized, forbidden, notFound, true));
        addMapped(new MatrixCase(
                "POST", "/api/v1/admin/orders/{orderNumber}/cancel", "/api/v1/admin/orders/CD-NOPE/cancel",
                unauthorized, forbidden, badRequest, true));

        // Phase 4A Admin payments and refunds (Sections 7.15 and 9.6).
        addMapped(new MatrixCase("GET", "/api/v1/admin/payments", unauthorized, forbidden, ok, false));
        addMapped(new MatrixCase("GET", "/api/v1/admin/payments/{id}", "/api/v1/admin/payments/999999",
                unauthorized, forbidden, notFound, false));
        addMapped(new MatrixCase("POST", "/api/v1/admin/payments/{id}/refunds",
                "/api/v1/admin/payments/999999/refunds", unauthorized, forbidden, badRequest, true));
        addMapped(new MatrixCase("GET", "/api/v1/admin/refunds", unauthorized, forbidden, ok, false));
        addMapped(new MatrixCase("GET", "/api/v1/admin/refunds/{id}", "/api/v1/admin/refunds/999999",
                unauthorized, forbidden, notFound, false));
        addMapped(new MatrixCase("POST", "/api/v1/admin/refunds/{id}/confirm",
                "/api/v1/admin/refunds/999999/confirm", unauthorized, forbidden, notFound, true));
        addMapped(new MatrixCase("POST", "/api/v1/admin/refunds/{id}/cancel",
                "/api/v1/admin/refunds/999999/cancel", unauthorized, forbidden, notFound, true));

        Expected invalidSignature = new Expected(400, "INVALID_SIGNATURE");
        addMapped(new MatrixCase("POST", "/api/v1/webhooks/payments/{provider}", "/api/v1/webhooks/payments/fake",
                invalidSignature, invalidSignature, invalidSignature, false));
        addMapped(new MatrixCase("POST", "/api/v1/fake-gateway/checkout/{paymentReference}/simulate",
                "/api/v1/fake-gateway/checkout/FAKE-NOPE/simulate", unauthorized, badRequest, badRequest, true));
        // Empty-body validation runs before @PreAuthorize on body-bearing endpoints (same as simulate).
        addMapped(new MatrixCase(
                "POST", "/api/v1/fake-gateway/refunds/{paymentReference}/outcome",
                "/api/v1/fake-gateway/refunds/FAKE-NOPE/outcome", unauthorized, badRequest, badRequest, true));
        addMapped(new MatrixCase(
                "POST", "/api/v1/fake-gateway/refunds/{paymentReference}/confirm",
                "/api/v1/fake-gateway/refunds/FAKE-NOPE/confirm", unauthorized, forbidden, notFound, false));
        addMapped(new MatrixCase(
                "POST", "/api/v1/fake-gateway/payments/{paymentReference}/status",
                "/api/v1/fake-gateway/payments/FAKE-NOPE/status", unauthorized, badRequest, badRequest, true));

        // Section 8.6 path-pattern rows not yet backed by controllers. Permitted
        // public paths and authenticated paths fall through to 404 RESOURCE_NOT_FOUND;
        // protected prefixes produce exact 401/403 before any routing.
        addProbe(new MatrixCase("GET", "/api/v1/checkout/start", unauthorized, notFound, notFound, false));
        addProbe(new MatrixCase("GET", "/api/v1/admin/customers/999", unauthorized, forbidden, notFound, false));
        addProbe(new MatrixCase("GET", "/api/v1/unknown-route", unauthorized, forbidden, forbidden, false));
        addProbe(new MatrixCase("GET", "/actuator/health", unauthorized, forbidden, forbidden, false));
    }

    private void addMapped(MatrixCase matrixCase) {
        mappedCases.put(key(matrixCase), matrixCase);
    }

    private void addProbe(MatrixCase matrixCase) {
        patternProbeCases.put(key(matrixCase), matrixCase);
    }

    private static String key(MatrixCase matrixCase) {
        return matrixCase.method() + " " + matrixCase.pattern();
    }

    @Test
    void every_controller_route_has_a_matrix_case() {
        initCases();
        Set<String> mappedRoutes = new LinkedHashSet<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            RequestMappingInfo info = entry.getKey();
            Class<?> beanType = entry.getValue().getBeanType();
            if (!beanType.getName().startsWith("com.couzydrezz.")) {
                continue;
            }
            for (String pattern : info.getPatternValues()) {
                for (RequestMethod requestMethod : info.getMethodsCondition().getMethods()) {
                    mappedRoutes.add(requestMethod.name() + " " + pattern);
                }
                if (info.getMethodsCondition().getMethods().isEmpty()) {
                    mappedRoutes.add("ANY " + pattern);
                }
            }
        }
        assertThat(mappedRoutes)
                .as("Every mapped controller route must have an authorization matrix case")
                .isNotEmpty()
                .allSatisfy(route -> assertThat(mappedCases)
                        .as("Missing authorization matrix case for " + route)
                        .containsKey(route));
    }

    @Test
    void authorization_matrix_enforces_exact_401_403_404_and_success_per_role() throws Exception {
        initCases();
        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "matrix-customer");
        String adminEmail = uniqueEmail("matrix-admin");
        adminBootstrapService.bootstrap(adminEmail, VALID_PASSWORD);
        TestSupport.CustomerSession admin = TestSupport.login(mockMvc, adminEmail, VALID_PASSWORD);
        Integer adminRoleCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_roles ur JOIN roles r ON r.id = ur.role_id "
                        + "WHERE ur.user_id = ? AND r.name = 'ADMIN'",
                Integer.class,
                admin.userId());
        assertThat(adminRoleCount).isEqualTo(1);

        Map<String, String> tokens = new LinkedHashMap<>();
        tokens.put("guest", null);
        tokens.put("customer", customer.accessToken());
        tokens.put("admin", admin.accessToken());

        List<MatrixCase> allCases = new java.util.ArrayList<>();
        allCases.addAll(mappedCases.values());
        allCases.addAll(patternProbeCases.values());

        for (MatrixCase matrixCase : allCases) {
            for (String role : List.of("guest", "customer", "admin")) {
                Expected expected = switch (role) {
                    case "guest" -> matrixCase.guest();
                    case "customer" -> matrixCase.customer();
                    default -> matrixCase.admin();
                };
                MvcResult result = mockMvc.perform(request(matrixCase, tokens.get(role)))
                        .andExpect(status().is(expected.status()))
                        .andReturn();
                if (expected.status() >= 400) {
                    assertThat(result.getResponse().getContentType())
                            .as(matrixCase.method() + " " + matrixCase.path() + " as " + role + " content type")
                            .startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                    JsonNode body = parse(result);
                    assertThat(body.get("code").asString())
                            .as(matrixCase.method() + " " + matrixCase.path() + " as " + role + " code")
                            .isEqualTo(expected.code());
                }
                if (matrixCase.method().equals("POST")
                        && matrixCase.path().equals("/api/v1/auth/register")
                        && expected.status() == 201) {
                    assertThat(result.getResponse().getHeader("Location")).isNotBlank();
                }
            }
        }
    }

    private MockHttpServletRequestBuilder request(MatrixCase matrixCase, String accessToken) {
        String method = matrixCase.method();
        String path = matrixCase.path();
        MockHttpServletRequestBuilder builder = switch (method) {
            case "GET" -> get(path);
            case "POST" -> post(path);
            case "PUT" -> put(path);
            case "PATCH" -> patch(path);
            case "DELETE" -> delete(path);
            default -> throw new IllegalArgumentException("Unsupported matrix method: " + method);
        };
        if (matrixCase.jsonBody()) {
            builder.contentType(MediaType.APPLICATION_JSON).content("{}");
        }
        if (accessToken != null) {
            builder.header("Authorization", "Bearer " + accessToken);
        }
        return builder;
    }

    @Test
    void a_customer_cannot_read_or_modify_another_customers_profile() throws Exception {
        TestSupport.CustomerSession first = registerCustomer(mockMvc, "own-a");
        TestSupport.CustomerSession second = registerCustomer(mockMvc, "own-b");

        mockMvc.perform(com.couzydrezz.support.TestSupport.bearer(
                        patch("/api/v1/account/profile")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(TestSupport.json(body("firstName", "Changed"))),
                        first.accessToken()))
                .andExpect(status().isOk());

        MvcResult secondProfile = mockMvc.perform(com.couzydrezz.support.TestSupport.bearer(
                        get("/api/v1/account/profile"), second.accessToken()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode secondJson = parse(secondProfile);
        assertThat(secondJson.get("id").asLong()).isEqualTo(second.userId()).isNotEqualTo(first.userId());
        assertThat(secondJson.get("firstName").asString()).isEqualTo("Test");
        assertThat(secondProfile.getResponse().getContentAsString())
                .doesNotContain(first.email())
                .doesNotContain("passwordHash")
                .doesNotContain("$2a$");
    }
}

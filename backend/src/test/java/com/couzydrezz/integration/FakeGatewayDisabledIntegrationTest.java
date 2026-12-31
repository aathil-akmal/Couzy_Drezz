package com.couzydrezz.integration;

import static com.couzydrezz.support.TestSupport.VALID_PASSWORD;
import static com.couzydrezz.support.TestSupport.bearer;
import static com.couzydrezz.support.TestSupport.registerCustomer;
import static com.couzydrezz.support.TestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.couzydrezz.payment.api.PaymentGateway;
import com.couzydrezz.payment.controller.FakeGatewayController;
import com.couzydrezz.support.TestSupport;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * A non-fake provider must not expose the local fake-gateway simulator. The
 * configured provider has credentials, and the payment gateway bean is mocked
 * here because the real PayHere adapter is a Phase 4 carry-over.
 */
@TestPropertySource(properties = {
    "app.payments.provider=payhere",
    "app.payments.payhere-merchant-id=1234567",
    "app.payments.payhere-merchant-secret=placeholder-payhere-secret",
    "app.payments.fake-merchant-secret=non-default-fake-secret"
})
class FakeGatewayDisabledIntegrationTest extends AbstractMySqlIntegrationTest {

    @MockitoBean
    private PaymentGateway paymentGateway;

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    void payment_config_reports_the_fake_gateway_as_disabled() throws Exception {
        mockMvc.perform(get("/api/v1/payments/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fakeGatewayEnabled").value(false));
    }

    @Test
    void simulate_endpoint_is_not_registered_and_returns_404_for_a_customer() throws Exception {
        assertThat(applicationContext.getBeanProvider(FakeGatewayController.class).getIfAvailable())
                .isNull();
        assertThat(handlerMapping.getHandlerMethods().keySet().stream()
                        .flatMap(info -> info.getPatternValues().stream())
                        .filter(pattern -> pattern.startsWith("/api/v1/fake-gateway")))
                .isEmpty();

        TestSupport.CustomerSession customer = registerCustomer(mockMvc, "fake-disabled");
        mockMvc.perform(bearer(
                        post("/api/v1/fake-gateway/checkout/FAKE-NOPE/simulate")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"outcome\":\"SUCCESS\"}"),
                        customer.accessToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void all_fake_gateway_control_endpoints_return_404_for_an_admin() throws Exception {
        String adminEmail = uniqueEmail("fake-disabled-admin");
        adminBootstrapService.bootstrap(adminEmail, VALID_PASSWORD);
        TestSupport.CustomerSession admin = TestSupport.login(mockMvc, adminEmail, VALID_PASSWORD);

        List<MockHttpServletRequestBuilder> controlAttempts = List.of(
                post("/api/v1/fake-gateway/checkout/FAKE-NOPE/simulate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"SUCCESS\"}"),
                post("/api/v1/fake-gateway/refunds/FAKE-NOPE/outcome")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"REJECTED\"}"),
                post("/api/v1/fake-gateway/refunds/FAKE-NOPE/confirm"),
                post("/api/v1/fake-gateway/payments/FAKE-NOPE/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"PAID\"}"));

        for (MockHttpServletRequestBuilder attempt : controlAttempts) {
            mockMvc.perform(bearer(attempt, admin.accessToken()))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }
    }
}

package com.couzydrezz.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.couzydrezz.config.OrderProperties;
import com.couzydrezz.config.PaymentProperties;
import com.couzydrezz.payment.api.PaymentGateway;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

class PaymentGatewayConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(PaymentGatewayConfig.class, TestConfig.class);

    @Test
    void prod_profile_rejects_fake_provider_even_with_a_custom_fake_secret() {
        assertStartupFails(
                runner.withInitializer(prodProfile())
                        .withPropertyValues(
                                "app.payments.provider=fake",
                                "app.payments.fake-merchant-secret=a-custom-fake-secret"),
                "PAYMENT_PROVIDER=fake is not permitted under the prod profile. Configure "
                        + "PAYMENT_PROVIDER=payhere with PAYHERE_MERCHANT_ID and PAYHERE_MERCHANT_SECRET.");
    }

    @Test
    void prod_profile_rejects_payhere_with_missing_credentials() {
        assertStartupFails(
                runner.withInitializer(prodProfile())
                        .withPropertyValues(
                                "app.payments.provider=payhere",
                                "app.payments.fake-merchant-secret=a-custom-fake-secret",
                                "app.payments.payhere-merchant-id=",
                                "app.payments.payhere-merchant-secret="),
                "PAYMENT_PROVIDER=payhere requires PAYHERE_MERCHANT_ID and PAYHERE_MERCHANT_SECRET under the "
                        + "prod profile; the fake adapter is not available in prod.");
    }

    @Test
    void prod_profile_rejects_the_default_fake_merchant_secret() {
        assertStartupFails(
                runner.withInitializer(prodProfile())
                        .withPropertyValues(
                                "app.payments.provider=payhere",
                                "app.payments.payhere-merchant-id=1234567",
                                "app.payments.payhere-merchant-secret=prod-payhere-secret"),
                "PAYMENT_FAKE_MERCHANT_SECRET must not use the default development value under the prod profile. "
                        + "Set a unique secret or remove the fake merchant configuration.");
    }

    @Test
    void prod_profile_still_fails_for_real_payhere_credentials_until_the_adapter_exists() {
        assertStartupFails(
                runner.withInitializer(prodProfile())
                        .withPropertyValues(
                                "app.payments.provider=payhere",
                                "app.payments.payhere-merchant-id=1234567",
                                "app.payments.payhere-merchant-secret=prod-payhere-secret",
                                "app.payments.fake-merchant-secret=a-custom-fake-secret"),
                "The real PayHere adapter is not part of Phase 3; PAYMENT_PROVIDER=payhere cannot start with "
                        + "credentials yet.");
    }

    @Test
    void dev_profile_allows_the_fake_provider_with_the_default_secret() {
        assertSelectsFakeGateway(
                runner.withInitializer(profiles("dev"))
                        .withPropertyValues("app.payments.provider=fake"));
    }

    @Test
    void dev_profile_allows_payhere_blank_credentials_fallback_to_fake() {
        assertSelectsFakeGateway(
                runner.withInitializer(profiles("dev"))
                        .withPropertyValues(
                                "app.payments.provider=payhere",
                                "app.payments.payhere-merchant-id=",
                                "app.payments.payhere-merchant-secret="));
    }

    @Test
    void dev_profile_starts_with_payhere_blank_credentials_and_blank_order_and_payment_settings() {
        runner.withInitializer(profiles("dev"))
                .withPropertyValues(
                        "app.payments.provider=payhere",
                        "app.payments.payhere-merchant-id=",
                        "app.payments.payhere-merchant-secret=",
                        "app.payments.notify-url=",
                        "app.payments.return-url=",
                        "app.payments.cancel-url=",
                        "app.orders.stock-reservation-minutes=")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(PaymentGateway.class);
                    assertThat(context.getBean(PaymentGateway.class)).isInstanceOf(FakePaymentGateway.class);
                    PaymentProperties payments = context.getBean(PaymentProperties.class);
                    assertThat(payments.notifyUrl())
                            .isEqualTo("http://localhost:8080/api/v1/webhooks/payments/fake");
                    assertThat(payments.returnUrl()).isEqualTo("http://localhost:5173/checkout/result");
                    assertThat(payments.cancelUrl()).isEqualTo("http://localhost:5173/checkout/result");
                    OrderProperties orders = context.getBean(OrderProperties.class);
                    assertThat(orders.stockReservationTtl()).isEqualTo(Duration.ofMinutes(30));
                });
    }

    @Test
    void test_profile_allows_payhere_blank_credentials_fallback_to_fake() {
        assertSelectsFakeGateway(
                runner.withInitializer(profiles("test"))
                        .withPropertyValues(
                                "app.payments.provider=payhere",
                                "app.payments.payhere-merchant-id=",
                                "app.payments.payhere-merchant-secret="));
    }

    @Test
    void other_profiles_cannot_use_the_fake_provider() {
        assertStartupFails(
                runner.withInitializer(profiles("staging"))
                        .withPropertyValues("app.payments.provider=fake"),
                "PAYMENT_PROVIDER=fake is only permitted under the dev and test profiles.");
    }

    @Test
    void other_profiles_cannot_fall_back_to_the_fake_provider() {
        assertStartupFails(
                runner.withInitializer(profiles("staging"))
                        .withPropertyValues(
                                "app.payments.provider=payhere",
                                "app.payments.payhere-merchant-id=",
                                "app.payments.payhere-merchant-secret="),
                "PAYMENT_PROVIDER=payhere requires PAYHERE_MERCHANT_ID and PAYHERE_MERCHANT_SECRET; the fake "
                        + "adapter fallback is only available under the dev and test profiles.");
    }

    @Test
    void unsupported_provider_is_rejected() {
        assertStartupFails(
                runner.withInitializer(profiles("dev"))
                        .withPropertyValues("app.payments.provider=stripe"),
                "Unsupported PAYMENT_PROVIDER: stripe");
    }

    private static ApplicationContextInitializer<ConfigurableApplicationContext> profiles(String... profiles) {
        return context -> context.getEnvironment().setActiveProfiles(profiles);
    }

    private static ApplicationContextInitializer<ConfigurableApplicationContext> prodProfile() {
        return context -> context.getEnvironment().setActiveProfiles("prod");
    }

    private static void assertSelectsFakeGateway(ApplicationContextRunner contextRunner) {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(PaymentGateway.class);
            assertThat(context.getBean(PaymentGateway.class)).isInstanceOf(FakePaymentGateway.class);
        });
    }

    private static void assertStartupFails(ApplicationContextRunner contextRunner, String expectedRootCause) {
        contextRunner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .hasRootCauseInstanceOf(IllegalStateException.class)
                    .hasRootCauseMessage(expectedRootCause);
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties({PaymentProperties.class, OrderProperties.class})
    static class TestConfig {

        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-27T10:00:00Z"), ZoneOffset.UTC);
        }
    }
}

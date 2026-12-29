package com.couzydrezz.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class Phase3PropertiesTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(PropertiesConfig.class);

    @Test
    void blank_order_values_bind_and_fall_back_to_defaults() {
        runner.withPropertyValues(
                        "app.orders.shipping-fee=",
                        "app.orders.currency= ",
                        "app.orders.stock-reservation-minutes=")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    OrderProperties properties = context.getBean(OrderProperties.class);
                    assertThat(properties.shippingFeeAmount()).isEqualByComparingTo("350.00");
                    assertThat(properties.currency()).isEqualTo("LKR");
                    assertThat(properties.stockReservationTtl()).isEqualTo(Duration.ofMinutes(30));
                });
    }

    @Test
    void blank_payment_provider_secrets_and_urls_bind_and_fall_back_to_local_defaults() {
        runner.withPropertyValues(
                        "app.payments.provider=",
                        "app.payments.fake-merchant-id=",
                        "app.payments.fake-merchant-secret=",
                        "app.payments.payhere-merchant-id=",
                        "app.payments.payhere-merchant-secret=",
                        "app.payments.notify-url=",
                        "app.payments.return-url=",
                        "app.payments.cancel-url=",
                        "app.payments.web-base-url=")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    PaymentProperties properties = context.getBean(PaymentProperties.class);
                    assertThat(properties.provider()).isEqualTo("fake");
                    assertThat(properties.fakeMerchantId()).isEqualTo(PaymentProperties.DEFAULT_FAKE_MERCHANT_ID);
                    assertThat(properties.fakeMerchantSecret()).isEqualTo(PaymentProperties.DEFAULT_FAKE_MERCHANT_SECRET);
                    assertThat(properties.payhereMerchantId()).isEmpty();
                    assertThat(properties.payhereMerchantSecret()).isEmpty();
                    assertThat(properties.notifyUrl())
                            .isEqualTo("http://localhost:8080/api/v1/webhooks/payments/fake");
                    assertThat(properties.returnUrl()).isEqualTo("http://localhost:5173/checkout/result");
                    assertThat(properties.cancelUrl()).isEqualTo("http://localhost:5173/checkout/result");
                    assertThat(properties.webBaseUrl()).isEqualTo("http://localhost:5173");
                });
    }

    @Test
    void explicit_order_and_payment_values_are_trimmed_and_normalized() {
        runner.withPropertyValues(
                        "app.orders.shipping-fee= 500.5 ",
                        "app.orders.currency= usd ",
                        "app.orders.stock-reservation-minutes= 2 ",
                        "app.payments.provider= PayHere ",
                        "app.payments.web-base-url=http://localhost:5174/",
                        "app.payments.return-url=https://example.test/return")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    OrderProperties orders = context.getBean(OrderProperties.class);
                    assertThat(orders.shippingFeeAmount()).isEqualByComparingTo("500.50");
                    assertThat(orders.currency()).isEqualTo("USD");
                    assertThat(orders.stockReservationTtl()).isEqualTo(Duration.ofMinutes(2));
                    PaymentProperties payments = context.getBean(PaymentProperties.class);
                    assertThat(payments.provider()).isEqualTo("payhere");
                    assertThat(payments.webBaseUrl()).isEqualTo("http://localhost:5174");
                    assertThat(payments.returnUrl()).isEqualTo("https://example.test/return");
                    assertThat(payments.cancelUrl()).isEqualTo("http://localhost:5174/checkout/result");
                    assertThat(payments.notifyUrl())
                            .isEqualTo("http://localhost:8080/api/v1/webhooks/payments/fake");
                });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties({OrderProperties.class, PaymentProperties.class})
    static class PropertiesConfig {}
}

package com.couzydrezz.payment.gateway;

import com.couzydrezz.config.PaymentProperties;
import com.couzydrezz.payment.api.PaymentGateway;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Selects the active gateway adapter from configuration (Sections 9.1 and 9.10).
 * Phase 3 ships only the fake adapter. If the local .env still says
 * {@code PAYMENT_PROVIDER=payhere} with blank credentials, the fake adapter is
 * used so the demo stays runnable without editing .env; the real PayHere
 * adapter is a documented Phase 4 carry-over.
 */
@Configuration
public class PaymentGatewayConfig {

    private static final Logger log = LoggerFactory.getLogger(PaymentGatewayConfig.class);

    @Bean
    public PaymentGateway paymentGateway(PaymentProperties properties, Clock clock) {
        String provider = properties.provider().toLowerCase();
        if ("fake".equals(provider)) {
            return new FakePaymentGateway(properties, clock);
        }
        if ("payhere".equals(provider)) {
            boolean credentialsMissing = properties.payhereMerchantId().isBlank()
                    || properties.payhereMerchantSecret().isBlank();
            if (credentialsMissing) {
                log.warn(
                        "PAYMENT_PROVIDER=payhere has no merchant credentials; using the Phase 3 fake adapter. "
                                + "The real PayHere adapter arrives in Phase 4.");
                return new FakePaymentGateway(properties, clock);
            }
            throw new IllegalStateException(
                    "The real PayHere adapter is not part of Phase 3; set PAYMENT_PROVIDER=fake or leave "
                            + "PAYHERE_MERCHANT_ID/SECRET blank to use the fake adapter locally.");
        }
        throw new IllegalStateException("Unsupported PAYMENT_PROVIDER: " + provider);
    }
}

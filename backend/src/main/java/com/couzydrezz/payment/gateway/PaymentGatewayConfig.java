package com.couzydrezz.payment.gateway;

import com.couzydrezz.config.PaymentProperties;
import com.couzydrezz.payment.api.PaymentGateway;
import java.time.Clock;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/**
 * Selects the active gateway adapter from configuration (Sections 9.1 and 9.10).
 * Phase 3 ships only the fake adapter. Under {@code prod} the fake adapter and
 * its default development secret are rejected at startup; only a real provider
 * with credentials (still a Phase 4 carry-over) could start there. Under
 * {@code dev} and {@code test}, {@code PAYMENT_PROVIDER=payhere} with blank
 * credentials falls back to the fake adapter so the local demo stays runnable.
 */
@Configuration
public class PaymentGatewayConfig {

    public static final String FAKE_PROVIDER = "fake";
    public static final String PAYHERE_PROVIDER = "payhere";

    private static final Logger log = LoggerFactory.getLogger(PaymentGatewayConfig.class);

    @Bean
    public PaymentGateway paymentGateway(PaymentProperties properties, Clock clock, Environment environment) {
        String provider = normalizeProvider(properties.provider());
        if (!FAKE_PROVIDER.equals(provider) && !PAYHERE_PROVIDER.equals(provider)) {
            throw new IllegalStateException("Unsupported PAYMENT_PROVIDER: " + provider);
        }

        boolean prod = environment.acceptsProfiles(Profiles.of("prod"));
        boolean fakeProfile = environment.acceptsProfiles(Profiles.of("dev", "test"));
        boolean credentialsMissing =
                credentialsMissing(properties.payhereMerchantId(), properties.payhereMerchantSecret());

        if (prod) {
            if (FAKE_PROVIDER.equals(provider)) {
                throw new IllegalStateException(
                        "PAYMENT_PROVIDER=fake is not permitted under the prod profile. "
                                + "Configure PAYMENT_PROVIDER=payhere with PAYHERE_MERCHANT_ID and "
                                + "PAYHERE_MERCHANT_SECRET.");
            }
            if (credentialsMissing) {
                throw new IllegalStateException(
                        "PAYMENT_PROVIDER=payhere requires PAYHERE_MERCHANT_ID and PAYHERE_MERCHANT_SECRET "
                                + "under the prod profile; the fake adapter is not available in prod.");
            }
            if (PaymentProperties.DEFAULT_FAKE_MERCHANT_SECRET.equals(properties.fakeMerchantSecret())) {
                throw new IllegalStateException(
                        "PAYMENT_FAKE_MERCHANT_SECRET must not use the default development value under the prod "
                                + "profile. Set a unique secret or remove the fake merchant configuration.");
            }
            throw new IllegalStateException(
                    "The real PayHere adapter is not part of Phase 3; PAYMENT_PROVIDER=payhere cannot start "
                            + "with credentials yet.");
        }

        if (!fakeProfile) {
            if (FAKE_PROVIDER.equals(provider)) {
                throw new IllegalStateException(
                        "PAYMENT_PROVIDER=fake is only permitted under the dev and test profiles.");
            }
            if (credentialsMissing) {
                throw new IllegalStateException(
                        "PAYMENT_PROVIDER=payhere requires PAYHERE_MERCHANT_ID and PAYHERE_MERCHANT_SECRET; "
                                + "the fake adapter fallback is only available under the dev and test profiles.");
            }
            throw new IllegalStateException(
                    "The real PayHere adapter is not part of Phase 3; PAYMENT_PROVIDER=payhere cannot start "
                            + "with credentials yet.");
        }

        if (FAKE_PROVIDER.equals(provider)) {
            return new FakePaymentGateway(properties, clock);
        }
        if (credentialsMissing) {
            log.warn(
                    "PAYMENT_PROVIDER=payhere has no merchant credentials; using the Phase 3 fake adapter "
                            + "under the active local profile. The real PayHere adapter arrives in Phase 4.");
            return new FakePaymentGateway(properties, clock);
        }
        throw new IllegalStateException(
                "The real PayHere adapter is not part of Phase 3; PAYMENT_PROVIDER=payhere cannot start "
                        + "with credentials yet.");
    }

    /**
     * True when the configured provider resolves to the fake adapter. Shared by
     * the conditional fake-gateway controller and the public payment config
     * endpoint so both stay aligned with adapter selection.
     */
    public static boolean usesFakeAdapter(
            String provider, String payhereMerchantId, String payhereMerchantSecret) {
        String normalized = normalizeProvider(provider);
        if (FAKE_PROVIDER.equals(normalized)) {
            return true;
        }
        if (PAYHERE_PROVIDER.equals(normalized)) {
            return credentialsMissing(payhereMerchantId, payhereMerchantSecret);
        }
        return false;
    }

    private static String normalizeProvider(String provider) {
        return provider == null || provider.isBlank() ? FAKE_PROVIDER : provider.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean credentialsMissing(String merchantId, String merchantSecret) {
        return merchantId == null || merchantId.isBlank() || merchantSecret == null || merchantSecret.isBlank();
    }
}

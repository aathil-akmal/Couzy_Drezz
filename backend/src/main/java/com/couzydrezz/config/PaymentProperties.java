package com.couzydrezz.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Payment adapter configuration (Sections 9.10 and 13.4). Phase 3 implements
 * only the fake adapter; the real PayHere adapter is carried to Phase 4.
 */
@ConfigurationProperties(prefix = "app.payments")
public record PaymentProperties(
        String provider,
        String fakeMerchantId,
        String fakeMerchantSecret,
        String payhereMerchantId,
        String payhereMerchantSecret,
        String notifyUrl,
        String returnUrl,
        String cancelUrl,
        String webBaseUrl) {

    public static final String DEFAULT_FAKE_MERCHANT_ID = "1220000";
    public static final String DEFAULT_FAKE_MERCHANT_SECRET = "fake-local-merchant-secret";

    public PaymentProperties {
        provider = provider == null || provider.isBlank() ? "fake" : provider.trim().toLowerCase();
        fakeMerchantId = fakeMerchantId == null || fakeMerchantId.isBlank()
                ? DEFAULT_FAKE_MERCHANT_ID
                : fakeMerchantId.trim();
        fakeMerchantSecret = fakeMerchantSecret == null || fakeMerchantSecret.isBlank()
                ? DEFAULT_FAKE_MERCHANT_SECRET
                : fakeMerchantSecret.trim();
        payhereMerchantId = payhereMerchantId == null ? "" : payhereMerchantId.trim();
        payhereMerchantSecret = payhereMerchantSecret == null ? "" : payhereMerchantSecret.trim();
        webBaseUrl = webBaseUrl == null || webBaseUrl.isBlank() ? "http://localhost:5173" : trimTrailingSlash(webBaseUrl.trim());
        String defaultReturn = webBaseUrl + "/checkout/result";
        notifyUrl = notifyUrl == null || notifyUrl.isBlank()
                ? "http://localhost:8080/api/v1/webhooks/payments/fake"
                : notifyUrl.trim();
        returnUrl = returnUrl == null || returnUrl.isBlank() ? defaultReturn : returnUrl.trim();
        cancelUrl = cancelUrl == null || cancelUrl.isBlank() ? defaultReturn : cancelUrl.trim();
    }

    private static String trimTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}

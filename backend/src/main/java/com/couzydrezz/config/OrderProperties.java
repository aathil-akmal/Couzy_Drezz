package com.couzydrezz.config;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Order pricing and reservation configuration (Sections 9.9, 9.10 and 10.6).
 * Shipping is one configured flat fee, tax and discounts are zero in Phase 3,
 * and the hold window applies only to online payment orders.
 */
@ConfigurationProperties(prefix = "app.orders")
public record OrderProperties(String shippingFee, String currency, String stockReservationMinutes) {

    public OrderProperties {
        shippingFee = shippingFee == null || shippingFee.isBlank() ? "350.00" : shippingFee.trim();
        currency = currency == null || currency.isBlank() ? "LKR" : currency.trim().toUpperCase();
        stockReservationMinutes =
                stockReservationMinutes == null || stockReservationMinutes.isBlank() ? "30" : stockReservationMinutes.trim();
    }

    public BigDecimal shippingFeeAmount() {
        return new BigDecimal(shippingFee).setScale(2, RoundingMode.HALF_UP);
    }

    public Duration stockReservationTtl() {
        try {
            long minutes = Long.parseLong(stockReservationMinutes);
            return Duration.ofMinutes(Math.max(minutes, 1));
        } catch (NumberFormatException exception) {
            throw new IllegalStateException("STOCK_RESERVATION_MINUTES must be a positive integer.", exception);
        }
    }
}

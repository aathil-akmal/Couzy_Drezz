package com.couzydrezz.order.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.couzydrezz.cart.api.CartLine;
import com.couzydrezz.catalog.api.VariantDetail;
import com.couzydrezz.order.service.OrderPricingService.PricedOrder;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OrderPricingServiceTest {

    private final OrderPricingService pricing = new OrderPricingService();

    private static VariantDetail variant(long id, String price) {
        return new VariantDetail(
                id, 1L, "Dress", "dress", "SKU-" + id, "Blush", "M", null,
                new BigDecimal(price), "LKR", true, true, true, true);
    }

    @Test
    void line_totals_round_half_up_and_totals_are_summed_from_lines() {
        // Unit prices round HALF_UP to two decimals before lines are calculated,
        // then totals are summed from the rounded line totals.
        List<CartLine> lines = List.of(new CartLine(1L, 1), new CartLine(2L, 3));
        Map<Long, VariantDetail> details = Map.of(
                1L, variant(1L, "10.005"),
                2L, variant(2L, "1.005"));

        PricedOrder priced = pricing.price(lines, details, new BigDecimal("350.00"), "LKR");

        assertThat(priced.lines().get(0).unitPrice()).isEqualByComparingTo("10.01");
        assertThat(priced.lines().get(0).lineTotal()).isEqualByComparingTo("10.01");
        assertThat(priced.lines().get(1).unitPrice()).isEqualByComparingTo("1.01");
        assertThat(priced.lines().get(1).lineTotal()).isEqualByComparingTo("3.03");
        assertThat(priced.subtotal()).isEqualByComparingTo("13.04");
        assertThat(priced.shippingFee()).isEqualByComparingTo("350.00");
        assertThat(priced.taxTotal()).isEqualByComparingTo("0.00");
        assertThat(priced.discountTotal()).isEqualByComparingTo("0.00");
        assertThat(priced.grandTotal()).isEqualByComparingTo("363.04");
        assertThat(priced.grandTotal())
                .isEqualByComparingTo(priced.subtotal()
                        .add(priced.shippingFee())
                        .add(priced.taxTotal())
                        .subtract(priced.discountTotal()));
        assertThat(priced.currency()).isEqualTo("LKR");
    }

    @Test
    void prices_stay_decimal_strings_with_two_scale() {
        PricedOrder priced = pricing.price(
                List.of(new CartLine(7L, 2)),
                Map.of(7L, variant(7L, "1250")),
                new BigDecimal("350"),
                "LKR");
        assertThat(priced.lines().get(0).unitPrice().toPlainString()).isEqualTo("1250.00");
        assertThat(priced.lines().get(0).lineTotal().toPlainString()).isEqualTo("2500.00");
        assertThat(priced.grandTotal().toPlainString()).isEqualTo("2850.00");
    }
}

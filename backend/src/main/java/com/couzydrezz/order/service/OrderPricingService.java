package com.couzydrezz.order.service;

import com.couzydrezz.cart.api.CartLine;
import com.couzydrezz.catalog.api.VariantDetail;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Pure pricing rules (Sections 6.5 and 9.9): line total = unit price * quantity
 * rounded HALF_UP to two decimals, totals summed from line values, one flat
 * shipping fee, zero tax and discount in Phase 3. No floating point anywhere.
 */
@Service
public class OrderPricingService {

    private static final BigDecimal ZERO_MONEY = new BigDecimal("0.00");

    public PricedOrder price(
            List<CartLine> lines, Map<Long, VariantDetail> details, BigDecimal shippingFee, String currency) {
        List<PricedLine> pricedLines = new ArrayList<>();
        BigDecimal subtotal = ZERO_MONEY;
        if (lines != null) {
            for (CartLine line : lines) {
                VariantDetail detail = details == null ? null : details.get(line.variantId());
                BigDecimal unitPrice = detail == null
                        ? ZERO_MONEY
                        : detail.unitPrice().setScale(2, RoundingMode.HALF_UP);
                BigDecimal lineTotal = unitPrice
                        .multiply(BigDecimal.valueOf(line.quantity()))
                        .setScale(2, RoundingMode.HALF_UP);
                subtotal = subtotal.add(lineTotal);
                pricedLines.add(new PricedLine(line.variantId(), line.quantity(), unitPrice, lineTotal));
            }
        }
        BigDecimal shipping = (shippingFee == null ? ZERO_MONEY : shippingFee).setScale(2, RoundingMode.HALF_UP);
        BigDecimal tax = ZERO_MONEY;
        BigDecimal discount = ZERO_MONEY;
        BigDecimal grandTotal = subtotal
                .add(shipping)
                .add(tax)
                .subtract(discount)
                .setScale(2, RoundingMode.HALF_UP);
        return new PricedOrder(
                List.copyOf(pricedLines),
                subtotal.setScale(2, RoundingMode.HALF_UP),
                shipping,
                tax,
                discount,
                grandTotal,
                currency);
    }

    public record PricedLine(long variantId, int quantity, BigDecimal unitPrice, BigDecimal lineTotal) {}

    public record PricedOrder(
            List<PricedLine> lines,
            BigDecimal subtotal,
            BigDecimal shippingFee,
            BigDecimal taxTotal,
            BigDecimal discountTotal,
            BigDecimal grandTotal,
            String currency) {}
}

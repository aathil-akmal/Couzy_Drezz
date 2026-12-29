package com.couzydrezz.order.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** Immutable snapshot row in {@code order_items} (Section 6.5); variant referenced by ID only. */
@Entity
@Table(name = "order_items")
public class OrderItemEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "variant_id", nullable = false)
    private Long variantId;

    @Column(name = "product_name", nullable = false, length = 200)
    private String productName;

    @Column(name = "product_slug", nullable = false, length = 220)
    private String productSlug;

    @Column(name = "variant_sku", nullable = false, length = 64)
    private String variantSku;

    @Column(name = "color_name", nullable = false, length = 60)
    private String colorName;

    @Column(name = "size_label", nullable = false, length = 30)
    private String sizeLabel;

    @Column(name = "image_url", length = 1000)
    private String imageUrl;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "line_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal lineTotal;

    protected OrderItemEntity() {}

    public OrderItemEntity(
            Long orderId,
            Long variantId,
            String productName,
            String productSlug,
            String variantSku,
            String colorName,
            String sizeLabel,
            String imageUrl,
            BigDecimal unitPrice,
            int quantity,
            BigDecimal lineTotal) {
        this.orderId = orderId;
        this.variantId = variantId;
        this.productName = productName;
        this.productSlug = productSlug;
        this.variantSku = variantSku;
        this.colorName = colorName;
        this.sizeLabel = sizeLabel;
        this.imageUrl = imageUrl;
        this.unitPrice = unitPrice;
        this.quantity = quantity;
        this.lineTotal = lineTotal;
    }

    public Long getId() {
        return id;
    }

    public Long getOrderId() {
        return orderId;
    }

    public Long getVariantId() {
        return variantId;
    }

    public String getProductName() {
        return productName;
    }

    public String getProductSlug() {
        return productSlug;
    }

    public String getVariantSku() {
        return variantSku;
    }

    public String getColorName() {
        return colorName;
    }

    public String getSizeLabel() {
        return sizeLabel;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getLineTotal() {
        return lineTotal;
    }
}

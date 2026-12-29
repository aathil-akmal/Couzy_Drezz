package com.couzydrezz.order.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Immutable address snapshot in {@code order_addresses} (Section 6.5), type SHIPPING or BILLING. */
@Entity
@Table(name = "order_addresses")
public class OrderAddressEntity {

    public static final String TYPE_SHIPPING = "SHIPPING";
    public static final String TYPE_BILLING = "BILLING";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "type", nullable = false, length = 10)
    private String type;

    @Column(name = "recipient_name", nullable = false, length = 160)
    private String recipientName;

    @Column(name = "phone", nullable = false, length = 30)
    private String phone;

    @Column(name = "line1", nullable = false, length = 200)
    private String line1;

    @Column(name = "line2", length = 200)
    private String line2;

    @Column(name = "province", nullable = false, length = 100)
    private String province;

    @Column(name = "district", nullable = false, length = 100)
    private String district;

    @Column(name = "city", nullable = false, length = 100)
    private String city;

    @Column(name = "postal_code", nullable = false, length = 5, columnDefinition = "char(5)")
    private String postalCode;

    @Column(name = "country_code", nullable = false, length = 2, columnDefinition = "char(2)")
    private String countryCode;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected OrderAddressEntity() {}

    public OrderAddressEntity(
            Long orderId,
            String type,
            String recipientName,
            String phone,
            String line1,
            String line2,
            String province,
            String district,
            String city,
            String postalCode,
            String countryCode,
            Instant createdAt) {
        this.orderId = orderId;
        this.type = type;
        this.recipientName = recipientName;
        this.phone = phone;
        this.line1 = line1;
        this.line2 = line2;
        this.province = province;
        this.district = district;
        this.city = city;
        this.postalCode = postalCode;
        this.countryCode = countryCode;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public Long getOrderId() {
        return orderId;
    }

    public String getType() {
        return type;
    }

    public String getRecipientName() {
        return recipientName;
    }

    public String getPhone() {
        return phone;
    }

    public String getLine1() {
        return line1;
    }

    public String getLine2() {
        return line2;
    }

    public String getProvince() {
        return province;
    }

    public String getDistrict() {
        return district;
    }

    public String getCity() {
        return city;
    }

    public String getPostalCode() {
        return postalCode;
    }

    public String getCountryCode() {
        return countryCode;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

package com.couzydrezz.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Append-only row in {@code inventory_movements} (Section 4.4). No setters:
 * rows are never updated or deleted. {@code orderId} is stored as an ID only
 * and has no foreign key until Phase 3 creates {@code orders}.
 */
@Entity
@Table(name = "inventory_movements")
public class InventoryMovementEntity {

    public static final String TYPE_STOCK_IN = "STOCK_IN";
    public static final String TYPE_ADJUSTMENT = "ADJUSTMENT";
    public static final String TYPE_RESERVATION = "RESERVATION";
    public static final String TYPE_RELEASE = "RELEASE";
    public static final String TYPE_SALE = "SALE";
    public static final String TYPE_RETURN = "RETURN";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "variant_id", nullable = false)
    private Long variantId;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "type", nullable = false, length = 30)
    private String type;

    @Column(name = "on_hand_delta", nullable = false)
    private int onHandDelta;

    @Column(name = "reserved_delta", nullable = false)
    private int reservedDelta;

    @Column(name = "reason", length = 255)
    private String reason;

    @Column(name = "actor_user_id")
    private Long actorUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected InventoryMovementEntity() {}

    public InventoryMovementEntity(
            Long variantId,
            Long orderId,
            String type,
            int onHandDelta,
            int reservedDelta,
            String reason,
            Long actorUserId,
            Instant now) {
        this.variantId = variantId;
        this.orderId = orderId;
        this.type = type;
        this.onHandDelta = onHandDelta;
        this.reservedDelta = reservedDelta;
        this.reason = reason;
        this.actorUserId = actorUserId;
        this.createdAt = now;
    }

    public Long getId() {
        return id;
    }

    public Long getVariantId() {
        return variantId;
    }

    public Long getOrderId() {
        return orderId;
    }

    public String getType() {
        return type;
    }

    public int getOnHandDelta() {
        return onHandDelta;
    }

    public int getReservedDelta() {
        return reservedDelta;
    }

    public String getReason() {
        return reason;
    }

    public Long getActorUserId() {
        return actorUserId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

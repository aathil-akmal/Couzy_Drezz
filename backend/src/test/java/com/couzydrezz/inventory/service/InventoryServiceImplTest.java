package com.couzydrezz.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.couzydrezz.catalog.api.CatalogVariantLookup;
import com.couzydrezz.inventory.api.StockLine;
import com.couzydrezz.inventory.api.StockReservationOutcome;
import com.couzydrezz.inventory.entity.InventoryEntity;
import com.couzydrezz.inventory.entity.InventoryMovementEntity;
import com.couzydrezz.inventory.repository.InventoryMovementRepository;
import com.couzydrezz.inventory.repository.InventoryRepository;
import com.couzydrezz.support.MutableClock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class InventoryServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-12-30T08:00:00Z");

    private InventoryRepository inventoryRepository;
    private InventoryMovementRepository movementRepository;
    private InventoryServiceImpl service;

    @BeforeEach
    void setUp() {
        inventoryRepository = mock(InventoryRepository.class);
        movementRepository = mock(InventoryMovementRepository.class);
        CatalogVariantLookup catalogVariantLookup = mock(CatalogVariantLookup.class);
        service = new InventoryServiceImpl(
                inventoryRepository, movementRepository, catalogVariantLookup, new MutableClock(NOW));
    }

    @Test
    void convert_reservation_to_sale_records_negative_on_hand_and_reserved_movement_deltas() {
        List<StockLine> lines = List.of(new StockLine(11L, 2), new StockLine(12L, 1));
        when(movementRepository.existsByOrderIdAndVariantIdAndType(5L, 11L, "SALE")).thenReturn(false);
        when(movementRepository.existsByOrderIdAndVariantIdAndType(5L, 12L, "SALE")).thenReturn(false);
        when(movementRepository.existsByOrderIdAndVariantIdAndType(eq(5L), anyLong(), eq("RELEASE")))
                .thenReturn(false);
        // Conditional sell updates report how many rows matched: both succeed.
        when(inventoryRepository.sell(eq(11L), eq(2), eq(NOW))).thenReturn(1);
        when(inventoryRepository.sell(eq(12L), eq(1), eq(NOW))).thenReturn(1);

        StockReservationOutcome outcome = service.convertReservationToSale(5L, lines, 99L, "Shipped order CD-1");

        assertThat(outcome.success()).isTrue();
        ArgumentCaptor<InventoryMovementEntity> captor = ArgumentCaptor.forClass(InventoryMovementEntity.class);
        verify(movementRepository, org.mockito.Mockito.times(2)).save(captor.capture());
        List<InventoryMovementEntity> saved = captor.getAllValues();
        assertThat(saved).extracting(InventoryMovementEntity::getType).containsOnly("SALE");
        assertThat(saved).extracting(InventoryMovementEntity::getVariantId).containsExactly(11L, 12L);
        assertThat(saved).extracting(InventoryMovementEntity::getOnHandDelta).containsExactly(-2, -1);
        assertThat(saved).extracting(InventoryMovementEntity::getReservedDelta).containsExactly(-2, -1);
        assertThat(saved).extracting(InventoryMovementEntity::getActorUserId).containsOnly(99L);
        assertThat(saved).extracting(InventoryMovementEntity::getOrderId).containsOnly(5L);
        verify(movementRepository).flush();
    }

    @Test
    void convert_reservation_to_sale_is_idempotent_when_sale_movement_already_exists() {
        List<StockLine> lines = List.of(new StockLine(11L, 2));
        when(movementRepository.existsByOrderIdAndVariantIdAndType(5L, 11L, "SALE")).thenReturn(true);

        StockReservationOutcome outcome = service.convertReservationToSale(5L, lines, 99L, "Replay");

        assertThat(outcome.success()).isTrue();
        verify(inventoryRepository, never()).sell(anyLong(), anyInt(), any());
        verify(movementRepository, never()).save(any());
    }

    @Test
    void convert_reservation_to_sale_refuses_when_reservation_was_already_released() {
        List<StockLine> lines = List.of(new StockLine(11L, 2));
        when(movementRepository.existsByOrderIdAndVariantIdAndType(5L, 11L, "SALE")).thenReturn(false);
        when(movementRepository.existsByOrderIdAndVariantIdAndType(5L, 11L, "RELEASE")).thenReturn(true);
        when(inventoryRepository.findByVariantId(11L)).thenReturn(Optional.of(inventory(11L, 5, 0)));

        StockReservationOutcome outcome = service.convertReservationToSale(5L, lines, 99L, "Shipped");

        assertThat(outcome.success()).isFalse();
        assertThat(outcome.failedVariantId()).isEqualTo(11L);
        assertThat(outcome.availableQuantity()).isEqualTo(5);
        verify(inventoryRepository, never()).sell(anyLong(), anyInt(), any());
        verify(movementRepository, never()).save(any());
    }

    @Test
    void convert_reservation_to_sale_refuses_when_the_conditional_update_loses_the_stock_race() {
        List<StockLine> lines = List.of(new StockLine(11L, 2));
        when(movementRepository.existsByOrderIdAndVariantIdAndType(eq(5L), eq(11L), any())).thenReturn(false);
        when(inventoryRepository.sell(11L, 2, NOW)).thenReturn(0);
        when(inventoryRepository.findByVariantId(11L)).thenReturn(Optional.of(inventory(11L, 5, 1)));

        StockReservationOutcome outcome = service.convertReservationToSale(5L, lines, 99L, "Shipped");

        assertThat(outcome.success()).isFalse();
        assertThat(outcome.failedVariantId()).isEqualTo(11L);
        assertThat(outcome.availableQuantity()).isEqualTo(4);
        verify(movementRepository, never()).save(any());
    }

    @Test
    void return_for_refused_cod_puts_quantity_back_on_hand_without_touching_reserved() {
        List<StockLine> lines = List.of(new StockLine(11L, 2));
        when(movementRepository.existsByOrderIdAndVariantIdAndType(5L, 11L, "RETURN")).thenReturn(false);
        when(inventoryRepository.returnStock(11L, 2, NOW)).thenReturn(1);

        StockReservationOutcome outcome = service.returnForOrder(5L, lines, 7L, "Refused COD");

        assertThat(outcome.success()).isTrue();
        ArgumentCaptor<InventoryMovementEntity> captor = ArgumentCaptor.forClass(InventoryMovementEntity.class);
        verify(movementRepository).save(captor.capture());
        InventoryMovementEntity movement = captor.getValue();
        assertThat(movement.getType()).isEqualTo("RETURN");
        assertThat(movement.getOnHandDelta()).isEqualTo(2);
        assertThat(movement.getReservedDelta()).isZero();
        assertThat(movement.getActorUserId()).isEqualTo(7L);
    }

    @Test
    void has_active_reservation_requires_reserved_and_no_release_or_sale_for_every_line() {
        List<StockLine> lines = List.of(new StockLine(11L, 1), new StockLine(12L, 1));
        when(movementRepository.existsByOrderIdAndVariantIdAndType(eq(5L), eq(11L), any())).thenAnswer(invocation -> {
            String type = invocation.getArgument(2);
            return "RESERVATION".equals(type);
        });
        when(movementRepository.existsByOrderIdAndVariantIdAndType(eq(5L), eq(12L), any())).thenAnswer(invocation -> {
            String type = invocation.getArgument(2);
            return "RESERVATION".equals(type) || "RELEASE".equals(type);
        });

        assertThat(service.hasActiveReservationForOrder(5L, lines)).isFalse();
        assertThat(service.hasActiveReservationForOrder(5L, List.of())).isFalse();
    }

    private static InventoryEntity inventory(long variantId, int onHand, int reserved) {
        InventoryEntity entity = new InventoryEntity(variantId, onHand, NOW);
        if (reserved > 0) {
            try {
                java.lang.reflect.Field field =
                        InventoryEntity.class.getDeclaredField("quantityReserved");
                field.setAccessible(true);
                field.set(entity, reserved);
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException(exception);
            }
        }
        return entity;
    }
}

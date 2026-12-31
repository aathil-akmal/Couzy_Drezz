package com.couzydrezz.inventory.service;

import com.couzydrezz.catalog.api.CatalogVariantLookup;
import com.couzydrezz.catalog.api.VariantSummary;
import com.couzydrezz.common.api.FieldViolation;
import com.couzydrezz.common.api.PageResponse;
import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.inventory.api.InventoryService;
import com.couzydrezz.inventory.api.InventorySnapshot;
import com.couzydrezz.inventory.api.OrderMovementView;
import com.couzydrezz.inventory.api.StockLine;
import com.couzydrezz.inventory.api.StockReservationOutcome;
import com.couzydrezz.inventory.dto.InventoryAdjustmentRequest;
import com.couzydrezz.inventory.dto.InventoryMovementResponse;
import com.couzydrezz.inventory.dto.InventoryViewResponse;
import com.couzydrezz.inventory.entity.InventoryEntity;
import com.couzydrezz.inventory.entity.InventoryMovementEntity;
import com.couzydrezz.inventory.repository.InventoryMovementRepository;
import com.couzydrezz.inventory.repository.InventoryRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inventory ledger and stock adjustments (Sections 4.4, 7.12, 10.6). Catalog
 * reaches this module only through {@link InventoryService}; variant details
 * are read through {@link CatalogVariantLookup}.
 */
@Service
public class InventoryServiceImpl implements InventoryService {

    private final InventoryRepository inventoryRepository;
    private final InventoryMovementRepository movementRepository;
    private final CatalogVariantLookup catalogVariantLookup;
    private final Clock clock;

    public InventoryServiceImpl(
            InventoryRepository inventoryRepository,
            InventoryMovementRepository movementRepository,
            CatalogVariantLookup catalogVariantLookup,
            Clock clock) {
        this.inventoryRepository = inventoryRepository;
        this.movementRepository = movementRepository;
        this.catalogVariantLookup = catalogVariantLookup;
        this.clock = clock;
    }

    @Override
    @Transactional
    public InventorySnapshot createForVariant(
            long variantId, int initialStock, Long actorUserId, String reason) {
        if (initialStock < 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_FAILED",
                    "Validation failed",
                    "Initial stock must not be negative.",
                    List.of(new FieldViolation("initialStock", "Initial stock must not be negative.")));
        }
        Instant now = clock.instant();
        InventoryEntity inventory = new InventoryEntity(variantId, initialStock, now);
        InventoryEntity saved = inventoryRepository.saveAndFlush(inventory);
        if (initialStock > 0) {
            String normalizedReason = reason == null || reason.isBlank() ? "Initial stock" : reason.trim();
            movementRepository.save(new InventoryMovementEntity(
                    variantId,
                    null,
                    InventoryMovementEntity.TYPE_STOCK_IN,
                    initialStock,
                    0,
                    normalizedReason,
                    actorUserId,
                    now));
        }
        return toSnapshot(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public InventorySnapshot findByVariantId(long variantId) {
        return inventoryRepository
                .findByVariantId(variantId)
                .map(InventoryServiceImpl::toSnapshot)
                .orElseThrow(() -> resourceNotFound("The inventory row does not exist."));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, InventorySnapshot> findSnapshots(Collection<Long> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, InventorySnapshot> result = new LinkedHashMap<>();
        for (InventoryEntity entity : inventoryRepository.findByVariantIdIn(variantIds)) {
            result.put(entity.getVariantId(), toSnapshot(entity));
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasMovements(long variantId) {
        return movementRepository.existsByVariantId(variantId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasMovementsForVariants(Collection<Long> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) {
            return false;
        }
        return movementRepository.existsByVariantIdIn(variantIds);
    }

    @Override
    @Transactional
    public StockReservationOutcome reserveForOrder(long orderId, List<StockLine> lines, String reason) {
        if (lines == null || lines.isEmpty()) {
            return StockReservationOutcome.insufficientStock(0L, 0);
        }
        Instant now = clock.instant();
        String normalizedReason = truncate(reason == null || reason.isBlank() ? "Order reservation" : reason.trim());
        for (StockLine line : lines) {
            if (movementRepository.existsByOrderIdAndVariantIdAndType(
                    orderId, line.variantId(), InventoryMovementEntity.TYPE_RESERVATION)) {
                continue;
            }
            int updated = inventoryRepository.reserve(line.variantId(), line.quantity(), now);
            if (updated == 0) {
                int available = inventoryRepository
                        .findByVariantId(line.variantId())
                        .map(InventoryEntity::availableQuantity)
                        .orElse(0);
                return StockReservationOutcome.insufficientStock(line.variantId(), available);
            }
            movementRepository.save(new InventoryMovementEntity(
                    line.variantId(),
                    orderId,
                    InventoryMovementEntity.TYPE_RESERVATION,
                    0,
                    line.quantity(),
                    normalizedReason,
                    null,
                    now));
        }
        movementRepository.flush();
        return StockReservationOutcome.ok();
    }

    @Override
    @Transactional
    public StockReservationOutcome releaseForOrder(long orderId, List<StockLine> lines, String reason) {
        if (lines == null || lines.isEmpty()) {
            return StockReservationOutcome.ok();
        }
        Instant now = clock.instant();
        String normalizedReason = truncate(reason == null || reason.isBlank() ? "Order cancellation" : reason.trim());
        for (StockLine line : lines) {
            if (movementRepository.existsByOrderIdAndVariantIdAndType(
                    orderId, line.variantId(), InventoryMovementEntity.TYPE_RELEASE)) {
                continue;
            }
            int updated = inventoryRepository.release(line.variantId(), line.quantity(), now);
            if (updated == 0) {
                int available = inventoryRepository
                        .findByVariantId(line.variantId())
                        .map(InventoryEntity::availableQuantity)
                        .orElse(0);
                return StockReservationOutcome.insufficientStock(line.variantId(), available);
            }
            movementRepository.save(new InventoryMovementEntity(
                    line.variantId(),
                    orderId,
                    InventoryMovementEntity.TYPE_RELEASE,
                    0,
                    -line.quantity(),
                    normalizedReason,
                    null,
                    now));
        }
        movementRepository.flush();
        return StockReservationOutcome.ok();
    }

    @Override
    @Transactional
    public StockReservationOutcome convertReservationToSale(
            long orderId, List<StockLine> lines, Long actorUserId, String reason) {
        if (lines == null || lines.isEmpty()) {
            return StockReservationOutcome.ok();
        }
        Instant now = clock.instant();
        String normalizedReason = truncate(reason == null || reason.isBlank() ? "Order shipped" : reason.trim());
        for (StockLine line : lines) {
            if (movementRepository.existsByOrderIdAndVariantIdAndType(
                    orderId, line.variantId(), InventoryMovementEntity.TYPE_SALE)) {
                continue;
            }
            if (movementRepository.existsByOrderIdAndVariantIdAndType(
                    orderId, line.variantId(), InventoryMovementEntity.TYPE_RELEASE)) {
                int available = inventoryRepository
                        .findByVariantId(line.variantId())
                        .map(InventoryEntity::availableQuantity)
                        .orElse(0);
                return StockReservationOutcome.insufficientStock(line.variantId(), available);
            }
            int updated = inventoryRepository.sell(line.variantId(), line.quantity(), now);
            if (updated == 0) {
                int available = inventoryRepository
                        .findByVariantId(line.variantId())
                        .map(InventoryEntity::availableQuantity)
                        .orElse(0);
                return StockReservationOutcome.insufficientStock(line.variantId(), available);
            }
            movementRepository.save(new InventoryMovementEntity(
                    line.variantId(),
                    orderId,
                    InventoryMovementEntity.TYPE_SALE,
                    -line.quantity(),
                    -line.quantity(),
                    normalizedReason,
                    actorUserId,
                    now));
        }
        movementRepository.flush();
        return StockReservationOutcome.ok();
    }

    @Override
    @Transactional
    public StockReservationOutcome returnForOrder(
            long orderId, List<StockLine> lines, Long actorUserId, String reason) {
        if (lines == null || lines.isEmpty()) {
            return StockReservationOutcome.ok();
        }
        Instant now = clock.instant();
        String normalizedReason = truncate(reason == null || reason.isBlank() ? "Refused delivery return" : reason.trim());
        for (StockLine line : lines) {
            if (movementRepository.existsByOrderIdAndVariantIdAndType(
                    orderId, line.variantId(), InventoryMovementEntity.TYPE_RETURN)) {
                continue;
            }
            int updated = inventoryRepository.returnStock(line.variantId(), line.quantity(), now);
            if (updated == 0) {
                return StockReservationOutcome.insufficientStock(line.variantId(), 0);
            }
            movementRepository.save(new InventoryMovementEntity(
                    line.variantId(),
                    orderId,
                    InventoryMovementEntity.TYPE_RETURN,
                    line.quantity(),
                    0,
                    normalizedReason,
                    actorUserId,
                    now));
        }
        movementRepository.flush();
        return StockReservationOutcome.ok();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasActiveReservationForOrder(long orderId, List<StockLine> lines) {
        if (lines == null || lines.isEmpty()) {
            return false;
        }
        for (StockLine line : lines) {
            boolean reserved = movementRepository.existsByOrderIdAndVariantIdAndType(
                    orderId, line.variantId(), InventoryMovementEntity.TYPE_RESERVATION);
            boolean released = movementRepository.existsByOrderIdAndVariantIdAndType(
                    orderId, line.variantId(), InventoryMovementEntity.TYPE_RELEASE);
            boolean sold = movementRepository.existsByOrderIdAndVariantIdAndType(
                    orderId, line.variantId(), InventoryMovementEntity.TYPE_SALE);
            if (!reserved || released || sold) {
                return false;
            }
        }
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderMovementView> findMovementsForOrder(long orderId) {
        return movementRepository.findByOrderIdOrderByCreatedAtAscIdAsc(orderId).stream()
                .map(movement -> new OrderMovementView(
                        movement.getId(),
                        movement.getVariantId(),
                        movement.getOrderId(),
                        movement.getType(),
                        movement.getOnHandDelta(),
                        movement.getReservedDelta(),
                        movement.getReason(),
                        movement.getActorUserId(),
                        movement.getCreatedAt()))
                .toList();
    }

    private static String truncate(String value) {
        return value.length() > 255 ? value.substring(0, 255) : value;
    }

    @Transactional(readOnly = true)
    public PageResponse<InventoryViewResponse> listInventory(
            String q, boolean lowStockOnly, int page, int pageSize) {
        validatePaging(page, pageSize);
        List<Long> matchingVariantIds = null;
        if (q != null && !q.isBlank()) {
            matchingVariantIds = catalogVariantLookup.findVariantIdsMatching(q.trim());
            if (matchingVariantIds.isEmpty()) {
                return PageResponse.of(List.of(), page, pageSize, 0);
            }
        }
        Page<InventoryEntity> inventoryPage = inventoryRepository.search(
                lowStockOnly,
                matchingVariantIds != null,
                matchingVariantIds == null ? List.of() : matchingVariantIds,
                PageRequest.of(page - 1, pageSize, Sort.by(Sort.Order.asc("variantId"))));
        List<Long> variantIds = inventoryPage.getContent().stream().map(InventoryEntity::getVariantId).toList();
        Map<Long, VariantSummary> summaries = catalogVariantLookup.findVariantSummaries(variantIds);
        Page<InventoryViewResponse> mapped = inventoryPage.map(entity -> toView(entity, summaries.get(entity.getVariantId())));
        return PageResponse.from(mapped);
    }

    @Transactional
    public InventoryViewResponse adjust(InventoryAdjustmentRequest request, Long actorUserId) {
        String type = request.type();
        Integer delta = request.onHandDelta();
        String reason = request.reason() == null ? null : request.reason().trim();
        if ("STOCK_IN".equals(type)) {
            if (delta == null || delta <= 0) {
                throw validation("onHandDelta", "STOCK_IN requires a positive onHandDelta.");
            }
            if (reason != null && reason.isEmpty()) {
                reason = null;
            }
        } else if ("ADJUSTMENT".equals(type)) {
            if (delta == null || delta == 0) {
                throw validation("onHandDelta", "ADJUSTMENT requires a non-zero onHandDelta.");
            }
            if (reason == null || reason.isEmpty()) {
                throw validation("reason", "ADJUSTMENT requires a reason.");
            }
        } else {
            throw validation("type", "type must be STOCK_IN or ADJUSTMENT.");
        }
        InventoryEntity inventory = inventoryRepository
                .findByVariantIdForUpdate(request.variantId())
                .orElseThrow(() -> resourceNotFound("The inventory row does not exist."));
        long newOnHand = (long) inventory.getQuantityOnHand() + delta;
        if (newOnHand < inventory.getQuantityReserved()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVENTORY_BELOW_RESERVED",
                    "Inventory below reserved",
                    "Adjusted stock may not drop below the reserved quantity.");
        }
        if (newOnHand > Integer.MAX_VALUE) {
            throw validation("onHandDelta", "The resulting stock level is too large.");
        }
        inventory.setQuantityOnHand((int) newOnHand);
        Instant now = clock.instant();
        inventory.touch(now);
        inventoryRepository.saveAndFlush(inventory);
        InventoryMovementEntity movement = new InventoryMovementEntity(
                inventory.getVariantId(),
                null,
                type,
                delta,
                0,
                reason,
                actorUserId,
                now);
        movementRepository.saveAndFlush(movement);
        Map<Long, VariantSummary> summaries =
                catalogVariantLookup.findVariantSummaries(List.of(inventory.getVariantId()));
        return toView(inventory, summaries.get(inventory.getVariantId()));
    }

    @Transactional(readOnly = true)
    public PageResponse<InventoryMovementResponse> listMovements(long variantId, int page, int pageSize) {
        validatePaging(page, pageSize);
        if (catalogVariantLookup.findVariantSummaries(List.of(variantId)).isEmpty()) {
            throw resourceNotFound("The variant does not exist.");
        }
        Page<InventoryMovementEntity> movements = movementRepository.findByVariantIdOrderByCreatedAtDescIdDesc(
                variantId, PageRequest.of(page - 1, pageSize));
        return PageResponse.from(movements.map(movement -> new InventoryMovementResponse(
                movement.getId(),
                movement.getVariantId(),
                movement.getOrderId(),
                movement.getType(),
                movement.getOnHandDelta(),
                movement.getReservedDelta(),
                movement.getReason(),
                movement.getActorUserId(),
                movement.getCreatedAt())));
    }

    private static InventoryViewResponse toView(InventoryEntity entity, VariantSummary summary) {
        return new InventoryViewResponse(
                entity.getVariantId(),
                summary == null ? null : summary.productId(),
                summary == null ? null : summary.productName(),
                summary == null ? null : summary.productSlug(),
                summary == null ? null : summary.sku(),
                summary == null ? null : summary.colorName(),
                summary == null ? null : summary.sizeLabel(),
                entity.getQuantityOnHand(),
                entity.getQuantityReserved(),
                entity.availableQuantity(),
                entity.getLowStockThreshold(),
                entity.isLowStock(),
                entity.getVersion(),
                entity.getUpdatedAt());
    }

    private static InventorySnapshot toSnapshot(InventoryEntity entity) {
        return new InventorySnapshot(
                entity.getVariantId(),
                entity.getQuantityOnHand(),
                entity.getQuantityReserved(),
                entity.availableQuantity(),
                entity.getLowStockThreshold(),
                entity.isLowStock(),
                entity.getVersion());
    }

    private static void validatePaging(int page, int pageSize) {
        if (page < 1) {
            throw validation("page", "Page must be 1 or greater.");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw validation("pageSize", "Page size must be between 1 and 100.");
        }
    }

    private static ApiException validation(String field, String message) {
        return new ApiException(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Validation failed",
                "One or more fields are invalid.",
                List.of(new FieldViolation(field, message)));
    }

    private static ApiException resourceNotFound(String detail) {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Resource not found", detail);
    }
}

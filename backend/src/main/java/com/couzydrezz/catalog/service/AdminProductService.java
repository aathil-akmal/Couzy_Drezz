package com.couzydrezz.catalog.service;

import com.couzydrezz.catalog.dto.AdminImageResponse;
import com.couzydrezz.catalog.dto.AdminProductDetailResponse;
import com.couzydrezz.catalog.dto.AdminProductSummaryResponse;
import com.couzydrezz.catalog.dto.CategoryRequest;
import com.couzydrezz.catalog.dto.ImageUpdateRequest;
import com.couzydrezz.catalog.dto.ImageUploadResponse;
import com.couzydrezz.catalog.dto.ProductColorCreateRequest;
import com.couzydrezz.catalog.dto.ProductColorUpdateRequest;
import com.couzydrezz.catalog.dto.ProductCreateRequest;
import com.couzydrezz.catalog.dto.ProductUpdateRequest;
import com.couzydrezz.catalog.dto.VariantCreateRequest;
import com.couzydrezz.catalog.dto.VariantUpdateRequest;
import com.couzydrezz.catalog.entity.CategoryEntity;
import com.couzydrezz.catalog.entity.ColorEntity;
import com.couzydrezz.catalog.entity.ProductColorEntity;
import com.couzydrezz.catalog.entity.ProductEntity;
import com.couzydrezz.catalog.entity.ProductImageEntity;
import com.couzydrezz.catalog.entity.ProductVariantEntity;
import com.couzydrezz.catalog.entity.SizeEntity;
import com.couzydrezz.catalog.repository.CategoryRepository;
import com.couzydrezz.catalog.repository.ColorRepository;
import com.couzydrezz.catalog.repository.ProductColorRepository;
import com.couzydrezz.catalog.repository.ProductImageRepository;
import com.couzydrezz.catalog.repository.ProductRepository;
import com.couzydrezz.catalog.repository.ProductVariantRepository;
import com.couzydrezz.catalog.repository.SizeRepository;
import com.couzydrezz.common.api.FieldViolation;
import com.couzydrezz.common.api.Money;
import com.couzydrezz.common.api.PageResponse;
import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.inventory.api.InventoryService;
import com.couzydrezz.inventory.api.InventorySnapshot;
import com.couzydrezz.storage.ImageSanitizer;
import com.couzydrezz.storage.MediaUrlResolver;
import com.couzydrezz.storage.StoragePort;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/** Admin product, colour, variant and image management (Section 7.11). */
@Service
public class AdminProductService {

    public static final String SKU_TAKEN = "SKU_TAKEN";

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ColorRepository colorRepository;
    private final SizeRepository sizeRepository;
    private final ProductColorRepository productColorRepository;
    private final ProductVariantRepository variantRepository;
    private final ProductImageRepository imageRepository;
    private final InventoryService inventoryService;
    private final StoragePort storagePort;
    private final ImageSanitizer imageSanitizer;
    private final MediaUrlResolver mediaUrlResolver;
    private final Clock clock;

    public AdminProductService(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            ColorRepository colorRepository,
            SizeRepository sizeRepository,
            ProductColorRepository productColorRepository,
            ProductVariantRepository variantRepository,
            ProductImageRepository imageRepository,
            InventoryService inventoryService,
            StoragePort storagePort,
            ImageSanitizer imageSanitizer,
            MediaUrlResolver mediaUrlResolver,
            Clock clock) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.colorRepository = colorRepository;
        this.sizeRepository = sizeRepository;
        this.productColorRepository = productColorRepository;
        this.variantRepository = variantRepository;
        this.imageRepository = imageRepository;
        this.inventoryService = inventoryService;
        this.storagePort = storagePort;
        this.imageSanitizer = imageSanitizer;
        this.mediaUrlResolver = mediaUrlResolver;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminProductSummaryResponse> list(
            String q, String status, Long categoryId, int page, int pageSize) {
        if (page < 1) {
            throw validation("page", "Page must be 1 or greater.");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw validation("pageSize", "Page size must be between 1 and 100.");
        }
        if (status != null && !status.isBlank() && !Set.of("DRAFT", "ACTIVE", "ARCHIVED").contains(status)) {
            throw validation("status", "status must be DRAFT, ACTIVE or ARCHIVED.");
        }
        String normalizedQ = q == null || q.isBlank() ? null : q.trim();
        String normalizedStatus = status == null || status.isBlank() ? null : status;
        Specification<ProductEntity> specification = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (normalizedQ != null) {
                String pattern = "%" + escapeLike(normalizedQ.toLowerCase()) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern, '!'),
                        cb.like(cb.lower(root.get("slug")), pattern, '!')));
            }
            if (normalizedStatus != null) {
                predicates.add(cb.equal(root.get("status"), normalizedStatus));
            }
            if (categoryId != null) {
                predicates.add(cb.equal(root.get("categoryId"), categoryId));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<ProductEntity> products = productRepository.findAll(
                specification,
                PageRequest.of(page - 1, pageSize, Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("id"))));
        List<AdminProductSummaryResponse> items = toSummaries(products.getContent());
        return PageResponse.of(items, page, pageSize, products.getTotalElements());
    }

    private List<AdminProductSummaryResponse> toSummaries(List<ProductEntity> products) {
        if (products.isEmpty()) {
            return List.of();
        }
        List<Long> productIds = products.stream().map(ProductEntity::getId).toList();
        Set<Long> categoryIds =
                products.stream().map(ProductEntity::getCategoryId).collect(Collectors.toSet());
        Map<Long, CategoryEntity> categories = categoryRepository.findAllById(categoryIds).stream()
                .collect(Collectors.toMap(CategoryEntity::getId, Function.identity()));
        Map<Long, List<ProductImageEntity>> imagesByProduct = imageRepository
                .findByProductIdInOrderByProductIdAscDisplayOrderAscIdAsc(productIds)
                .stream()
                .collect(Collectors.groupingBy(ProductImageEntity::getProductId));
        List<ProductColorEntity> productColors =
                productColorRepository.findByProductIdInOrderByProductIdAscDisplayOrderAscIdAsc(productIds);
        Map<Long, List<ProductColorEntity>> colorsByProduct = productColors.stream()
                .collect(Collectors.groupingBy(ProductColorEntity::getProductId));
        List<ProductVariantEntity> allVariants = productColors.isEmpty()
                ? List.of()
                : variantRepository.findByProductColorIdInOrderByIdAsc(
                        productColors.stream().map(ProductColorEntity::getId).toList());
        Map<Long, List<ProductVariantEntity>> variantsByProduct = new HashMap<>();
        Map<Long, ProductColorEntity> pcById = productColors.stream()
                .collect(Collectors.toMap(ProductColorEntity::getId, Function.identity()));
        for (ProductVariantEntity variant : allVariants) {
            ProductColorEntity pc = pcById.get(variant.getProductColorId());
            if (pc != null) {
                variantsByProduct.computeIfAbsent(pc.getProductId(), key -> new ArrayList<>()).add(variant);
            }
        }
        List<AdminProductSummaryResponse> items = new ArrayList<>();
        for (ProductEntity product : products) {
            List<ProductImageEntity> images = new ArrayList<>(imagesByProduct.getOrDefault(product.getId(), List.of()));
            images.sort(Comparator.comparingInt(ProductImageEntity::getDisplayOrder).thenComparing(ProductImageEntity::getId));
            ProductImageEntity primary = images.stream()
                    .filter(ProductImageEntity::isPrimary)
                    .findFirst()
                    .orElse(images.isEmpty() ? null : images.getFirst());
            List<ProductVariantEntity> variants = variantsByProduct.getOrDefault(product.getId(), List.of());
            BigDecimal priceFrom = null;
            for (ProductVariantEntity variant : variants) {
                if (!variant.isActive()) {
                    continue;
                }
                BigDecimal effective = ProductCatalogService.effectivePrice(product, variant);
                if (priceFrom == null || effective.compareTo(priceFrom) < 0) {
                    priceFrom = effective;
                }
            }
            if (priceFrom == null) {
                priceFrom = product.getBasePrice();
            }
            CategoryEntity category = categories.get(product.getCategoryId());
            items.add(new AdminProductSummaryResponse(
                    product.getId(),
                    product.getName(),
                    product.getSlug(),
                    product.getCategoryId(),
                    category == null ? null : category.getName(),
                    product.getStatus(),
                    Money.format(product.getBasePrice()),
                    Money.format(priceFrom),
                    product.getCurrency(),
                    product.isFeatured(),
                    variants.size(),
                    primary == null ? null : mediaUrlResolver.resolve(primary.getStorageKey()),
                    primary == null ? null : primary.getAltText(),
                    product.getVersion(),
                    product.getUpdatedAt()));
        }
        return items;
    }

    @Transactional
    public AdminProductDetailResponse create(ProductCreateRequest request) {
        requireCategory(request.categoryId());
        if (productRepository.existsBySlug(request.slug())) {
            throw slugTaken();
        }
        Instant now = clock.instant();
        ProductEntity product = new ProductEntity(
                request.categoryId(),
                request.name().trim(),
                request.slug(),
                trimToNull(request.shortDescription()),
                request.description().trim(),
                request.basePrice(),
                request.currency(),
                Boolean.TRUE.equals(request.isFeatured()),
                now);
        ProductEntity saved = productRepository.saveAndFlush(product);
        return toDetail(saved);
    }

    @Transactional(readOnly = true)
    public AdminProductDetailResponse get(Long id) {
        return toDetail(requireProduct(id));
    }

    @Transactional
    public AdminProductDetailResponse update(Long id, ProductUpdateRequest request) {
        ProductEntity product = requireProduct(id);
        if (request.version() != product.getVersion()) {
            throw staleResource();
        }
        if (productRepository.existsBySlugAndIdNot(request.slug(), id)) {
            throw slugTaken();
        }
        requireCategory(request.categoryId());
        String previousStatus = product.getStatus();
        String newStatus = request.status();
        if (ProductEntity.STATUS_ACTIVE.equals(newStatus) && !ProductEntity.STATUS_ACTIVE.equals(previousStatus)) {
            boolean hasActiveVariant = variantRepository.countPublishableActiveVariants(id) > 0;
            boolean hasPrimaryImage = imageRepository.existsByProductIdAndPrimaryTrue(id);
            if (!hasActiveVariant || !hasPrimaryImage) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "PRODUCT_NOT_PUBLISHABLE",
                        "Product not publishable",
                        "Publishing requires at least one active variant and a primary image.");
            }
        }
        product.setName(request.name().trim());
        product.setSlug(request.slug());
        product.setCategoryId(request.categoryId());
        product.setShortDescription(trimToNull(request.shortDescription()));
        product.setDescription(request.description().trim());
        product.setBasePrice(request.basePrice());
        product.setCurrency(request.currency());
        product.setFeatured(request.isFeatured());
        product.setStatus(newStatus);
        product.touch(clock.instant());
        ProductEntity saved = productRepository.saveAndFlush(product);
        return toDetail(saved);
    }

    @Transactional
    public void delete(Long id) {
        ProductEntity product = requireProduct(id);
        if (!ProductEntity.STATUS_DRAFT.equals(product.getStatus())) {
            throw inUse("Only a draft product can be deleted; archive or deactivate published products instead.");
        }
        List<ProductColorEntity> colors = productColorRepository.findByProductIdOrderByDisplayOrderAscIdAsc(id);
        List<Long> variantIds = colors.isEmpty()
                ? List.of()
                : variantRepository.findByProductColorIdInOrderByIdAsc(
                                colors.stream().map(ProductColorEntity::getId).toList())
                        .stream()
                        .map(ProductVariantEntity::getId)
                        .toList();
        if (!variantIds.isEmpty() && inventoryService.hasMovementsForVariants(variantIds)) {
            throw inUse("The product has recorded stock movements and cannot be deleted.");
        }
        List<ProductImageEntity> images = imageRepository.findByProductIdOrderByDisplayOrderAscIdAsc(id);
        List<String> keys = images.stream().map(ProductImageEntity::getStorageKey).toList();
        // Delete image rows explicitly before the product: MySQL rejects the combined
        // products -> product_colors (CASCADE) + product_images (SET NULL) cascade path.
        if (!images.isEmpty()) {
            imageRepository.deleteAll(images);
            imageRepository.flush();
        }
        productRepository.delete(product);
        productRepository.flush();
        deleteStoredFilesAfterCommit(keys);
    }

    @Transactional
    public AdminProductDetailResponse.AdminProductColorResponse addColor(
            Long productId, ProductColorCreateRequest request) {
        requireProduct(productId);
        if (!colorRepository.existsById(request.colorId())) {
            throw resourceNotFound("The colour does not exist.");
        }
        if (productColorRepository.findByProductIdAndColorId(productId, request.colorId()).isPresent()) {
            throw inUse("The colour is already attached to this product.");
        }
        int order = request.displayOrder() != null
                ? request.displayOrder()
                : nextColorOrder(productId);
        ProductColorEntity productColor =
                new ProductColorEntity(productId, request.colorId(), order, clock.instant());
        ProductColorEntity saved = productColorRepository.saveAndFlush(productColor);
        ColorEntity color = colorRepository.findById(saved.getColorId()).orElse(null);
        return toColorResponse(saved, color);
    }

    private int nextColorOrder(Long productId) {
        return productColorRepository.findByProductIdOrderByDisplayOrderAscIdAsc(productId).stream()
                .mapToInt(ProductColorEntity::getDisplayOrder)
                .max()
                .orElse(-1)
                + 1;
    }

    @Transactional
    public AdminProductDetailResponse.AdminProductColorResponse updateColor(
            Long productId, Long productColorId, ProductColorUpdateRequest request) {
        requireProduct(productId);
        ProductColorEntity productColor = productColorRepository
                .findByIdAndProductId(productColorId, productId)
                .orElseThrow(() -> resourceNotFound("The product colour does not exist."));
        if (request.displayOrder() != null) {
            productColor.setDisplayOrder(request.displayOrder());
        }
        productColor.setActive(request.isActive());
        ProductColorEntity saved = productColorRepository.saveAndFlush(productColor);
        ColorEntity color = colorRepository.findById(saved.getColorId()).orElse(null);
        return toColorResponse(saved, color);
    }

    @Transactional
    public void deleteColor(Long productId, Long productColorId) {
        requireProduct(productId);
        ProductColorEntity productColor = productColorRepository
                .findByIdAndProductId(productColorId, productId)
                .orElseThrow(() -> resourceNotFound("The product colour does not exist."));
        List<Long> variantIds = variantRepository.findByProductColorIdInOrderByIdAsc(List.of(productColor.getId()))
                .stream()
                .map(ProductVariantEntity::getId)
                .toList();
        if (!variantIds.isEmpty() && inventoryService.hasMovementsForVariants(variantIds)) {
            throw inUse("The colour has variants with stock movements; deactivate the colour instead.");
        }
        productColorRepository.delete(productColor);
        productColorRepository.flush();
    }

    @Transactional
    public AdminProductDetailResponse.AdminVariantResponse createVariant(
            Long productId, VariantCreateRequest request, Long actorUserId) {
        requireProduct(productId);
        ProductColorEntity productColor = productColorRepository
                .findByIdAndProductId(request.productColorId(), productId)
                .orElseThrow(() -> resourceNotFound("The product colour does not exist."));
        SizeEntity size = sizeRepository
                .findById(request.sizeId())
                .orElseThrow(() -> resourceNotFound("The size does not exist."));
        String sku = request.sku().trim();
        if (variantRepository.existsBySku(sku)) {
            throw skuTaken();
        }
        if (variantRepository.findByProductColorIdAndSizeId(productColor.getId(), size.getId()).isPresent()) {
            throw inUse("A variant already exists for this colour and size.");
        }
        int initialStock = request.initialStock() == null ? 0 : request.initialStock();
        ProductEntity product = requireProduct(productId);
        ProductVariantEntity variant = new ProductVariantEntity(
                productColor.getId(), size.getId(), sku, request.priceOverride(), clock.instant());
        ProductVariantEntity saved = variantRepository.saveAndFlush(variant);
        inventoryService.createForVariant(
                saved.getId(), initialStock, actorUserId, initialStock > 0 ? "Initial stock" : null);
        InventorySnapshot snapshot = inventoryService.findByVariantId(saved.getId());
        return toVariantResponse(product, saved, productColor, size, snapshot);
    }

    @Transactional
    public AdminProductDetailResponse.AdminVariantResponse updateVariant(
            Long productId, Long variantId, VariantUpdateRequest request) {
        ProductEntity product = requireProduct(productId);
        ProductVariantEntity variant = variantRepository
                .findById(variantId)
                .orElseThrow(() -> resourceNotFound("The variant does not exist."));
        ProductColorEntity productColor = productColorRepository
                .findByIdAndProductId(variant.getProductColorId(), productId)
                .orElseThrow(() -> resourceNotFound("The variant does not exist."));
        if (request.version() != variant.getVersion()) {
            throw staleResource();
        }
        variant.setPriceOverride(request.priceOverride());
        variant.setActive(request.isActive());
        variant.touch(clock.instant());
        ProductVariantEntity saved = variantRepository.saveAndFlush(variant);
        SizeEntity size = sizeRepository.findById(saved.getSizeId()).orElse(null);
        InventorySnapshot snapshot = inventoryService.findByVariantId(saved.getId());
        return toVariantResponse(product, saved, productColor, size, snapshot);
    }

    @Transactional
    public void deleteVariant(Long productId, Long variantId) {
        requireProduct(productId);
        ProductVariantEntity variant = variantRepository
                .findById(variantId)
                .orElseThrow(() -> resourceNotFound("The variant does not exist."));
        productColorRepository
                .findByIdAndProductId(variant.getProductColorId(), productId)
                .orElseThrow(() -> resourceNotFound("The variant does not exist."));
        if (inventoryService.hasMovements(variantId)) {
            variant.setActive(false);
            variant.touch(clock.instant());
            variantRepository.saveAndFlush(variant);
            return;
        }
        variantRepository.delete(variant);
        variantRepository.flush();
    }

    @Transactional
    public ImageUploadResponse uploadImage(
            Long productId,
            MultipartFile file,
            String altText,
            Long productColorId,
            Integer displayOrder,
            Boolean isPrimary) {
        requireProduct(productId);
        String normalizedAlt = altText == null ? "" : altText.trim();
        if (normalizedAlt.isEmpty() || normalizedAlt.length() > 255) {
            throw validation("altText", "altText is required and must be at most 255 characters.");
        }
        if (displayOrder != null && displayOrder < 0) {
            throw validation("displayOrder", "displayOrder must not be negative.");
        }
        if (productColorId != null) {
            productColorRepository
                    .findByIdAndProductId(productColorId, productId)
                    .orElseThrow(() -> resourceNotFound("The product colour does not exist."));
        }
        if (file == null || file.isEmpty()) {
            throw validation("file", "An image file is required.");
        }
        if (file.getSize() > ImageSanitizer.MAX_BYTES) {
            throw ImageSanitizer.tooLarge();
        }
        byte[] raw;
        try {
            raw = file.getBytes();
        } catch (java.io.IOException exception) {
            throw validation("file", "The image could not be read.");
        }
        ImageSanitizer.SanitizedImage sanitized = imageSanitizer.sanitize(raw);
        String storageKey = "products/" + productId + "/"
                + UUID.randomUUID().toString().replace("-", "") + "." + sanitized.extension();

        List<ProductImageEntity> existing = imageRepository.findByProductIdOrderByDisplayOrderAscIdAsc(productId);
        boolean makePrimary = Boolean.TRUE.equals(isPrimary) || existing.isEmpty();
        if (makePrimary) {
            for (ProductImageEntity image : existing) {
                if (image.isPrimary()) {
                    image.setPrimary(false);
                }
            }
        }
        int order = displayOrder != null
                ? displayOrder
                : existing.stream().mapToInt(ProductImageEntity::getDisplayOrder).max().orElse(-1) + 1;
        ProductImageEntity image = new ProductImageEntity(
                productId, productColorId, storageKey, normalizedAlt, order, makePrimary, clock.instant());
        storagePort.put(storageKey, sanitized.bytes());
        deleteOnRollback(storageKey);
        ProductImageEntity saved = imageRepository.saveAndFlush(image);
        return new ImageUploadResponse(
                saved.getId(),
                mediaUrlResolver.resolve(saved.getStorageKey()),
                saved.getAltText(),
                saved.getProductColorId(),
                saved.getDisplayOrder(),
                saved.isPrimary());
    }

    @Transactional
    public ImageUploadResponse updateImage(Long productId, Long imageId, ImageUpdateRequest request) {
        requireProduct(productId);
        if (request.productColorId() != null) {
            productColorRepository
                    .findByIdAndProductId(request.productColorId(), productId)
                    .orElseThrow(() -> resourceNotFound("The product colour does not exist."));
        }
        List<ProductImageEntity> images = imageRepository.findByProductIdOrderByDisplayOrderAscIdAsc(productId);
        ProductImageEntity image = images.stream()
                .filter(candidate -> candidate.getId().equals(imageId))
                .findFirst()
                .orElseThrow(() -> resourceNotFound("The image does not exist."));
        if (request.isPrimary()) {
            for (ProductImageEntity other : images) {
                if (!other.getId().equals(imageId) && other.isPrimary()) {
                    other.setPrimary(false);
                }
            }
            image.setPrimary(true);
        } else if (image.isPrimary()) {
            ProductImageEntity replacement = images.stream()
                    .filter(other -> !other.getId().equals(imageId))
                    .findFirst()
                    .orElse(null);
            if (replacement == null) {
                throw inUse("A product with images must keep one primary image.");
            }
            replacement.setPrimary(true);
            image.setPrimary(false);
        }
        image.setAltText(request.altText().trim());
        image.setProductColorId(request.productColorId());
        if (request.displayOrder() != null) {
            image.setDisplayOrder(request.displayOrder());
        }
        imageRepository.saveAllAndFlush(images);
        return new ImageUploadResponse(
                image.getId(),
                mediaUrlResolver.resolve(image.getStorageKey()),
                image.getAltText(),
                image.getProductColorId(),
                image.getDisplayOrder(),
                image.isPrimary());
    }

    @Transactional
    public void deleteImage(Long productId, Long imageId) {
        requireProduct(productId);
        List<ProductImageEntity> images = imageRepository.findByProductIdOrderByDisplayOrderAscIdAsc(productId);
        ProductImageEntity image = images.stream()
                .filter(candidate -> candidate.getId().equals(imageId))
                .findFirst()
                .orElseThrow(() -> resourceNotFound("The image does not exist."));
        boolean wasPrimary = image.isPrimary();
        ProductImageEntity replacement = images.stream()
                .filter(other -> !other.getId().equals(imageId))
                .findFirst()
                .orElse(null);
        if (wasPrimary && replacement != null) {
            replacement.setPrimary(true);
        }
        String key = image.getStorageKey();
        imageRepository.delete(image);
        imageRepository.flush();
        if (wasPrimary && replacement != null) {
            imageRepository.saveAndFlush(replacement);
        }
        deleteStoredFilesAfterCommit(List.of(key));
    }

    private AdminProductDetailResponse toDetail(ProductEntity product) {
        Long productId = product.getId();
        CategoryEntity category = categoryRepository.findById(product.getCategoryId()).orElse(null);
        if (category == null) {
            throw resourceNotFound("The category does not exist.");
        }
        List<ProductImageEntity> images = imageRepository.findByProductIdOrderByDisplayOrderAscIdAsc(productId);
        images.sort(Comparator.comparingInt(ProductImageEntity::getDisplayOrder).thenComparing(ProductImageEntity::getId));
        List<ProductImageEntity> primaryFirst = new ArrayList<>(images);
        primaryFirst.sort(Comparator
                .comparing((ProductImageEntity image) -> !image.isPrimary())
                .thenComparingInt(ProductImageEntity::getDisplayOrder)
                .thenComparing(ProductImageEntity::getId));
        List<AdminImageResponse> imageResponses = primaryFirst.stream()
                .map(image -> new AdminImageResponse(
                        image.getId(),
                        mediaUrlResolver.resolve(image.getStorageKey()),
                        image.getAltText(),
                        image.getProductColorId(),
                        image.getDisplayOrder(),
                        image.isPrimary()))
                .toList();
        List<ProductColorEntity> productColors =
                productColorRepository.findByProductIdOrderByDisplayOrderAscIdAsc(productId);
        Set<Long> colorIds = productColors.stream().map(ProductColorEntity::getColorId).collect(Collectors.toSet());
        Map<Long, ColorEntity> colors = colorRepository.findAllById(colorIds).stream()
                .collect(Collectors.toMap(ColorEntity::getId, Function.identity()));
        List<AdminProductDetailResponse.AdminProductColorResponse> colorResponses = productColors.stream()
                .map(pc -> toColorResponse(pc, colors.get(pc.getColorId())))
                .toList();
        List<ProductVariantEntity> variants = productColors.isEmpty()
                ? List.of()
                : variantRepository.findByProductColorIdInOrderByIdAsc(
                        productColors.stream().map(ProductColorEntity::getId).toList());
        Set<Long> sizeIds = variants.stream().map(ProductVariantEntity::getSizeId).collect(Collectors.toSet());
        Map<Long, SizeEntity> sizes = sizeRepository.findAllById(sizeIds).stream()
                .collect(Collectors.toMap(SizeEntity::getId, Function.identity()));
        Map<Long, ProductColorEntity> pcById = productColors.stream()
                .collect(Collectors.toMap(ProductColorEntity::getId, Function.identity()));
        Map<Long, InventorySnapshot> inventory = variants.isEmpty()
                ? Map.of()
                : inventoryService.findSnapshots(variants.stream().map(ProductVariantEntity::getId).toList());
        List<ProductVariantEntity> orderedVariants = new ArrayList<>(variants);
        orderedVariants.sort(Comparator
                .comparingInt((ProductVariantEntity v) -> {
                    ProductColorEntity pc = pcById.get(v.getProductColorId());
                    return pc == null ? 0 : pc.getDisplayOrder();
                })
                .thenComparingLong(ProductVariantEntity::getId));
        List<AdminProductDetailResponse.AdminVariantResponse> variantResponses = new ArrayList<>();
        for (ProductVariantEntity variant : orderedVariants) {
            ProductColorEntity pc = pcById.get(variant.getProductColorId());
            SizeEntity size = sizes.get(variant.getSizeId());
            InventorySnapshot snapshot = inventory.get(variant.getId());
            variantResponses.add(toVariantResponse(product, variant, pc, size, snapshot));
        }
        return new AdminProductDetailResponse(
                product.getId(),
                product.getName(),
                product.getSlug(),
                product.getCategoryId(),
                category.getName(),
                category.getSlug(),
                product.getShortDescription(),
                product.getDescription(),
                Money.format(product.getBasePrice()),
                product.getCurrency(),
                product.getStatus(),
                product.isFeatured(),
                product.getRatingAverage(),
                product.getReviewCount(),
                product.getVersion(),
                product.getCreatedAt(),
                product.getUpdatedAt(),
                imageResponses,
                colorResponses,
                variantResponses);
    }

    private AdminProductDetailResponse.AdminVariantResponse toVariantResponse(
            ProductEntity product,
            ProductVariantEntity variant,
            ProductColorEntity productColor,
            SizeEntity size,
            InventorySnapshot snapshot) {
        String priceOverride = variant.getPriceOverride() == null ? null : Money.format(variant.getPriceOverride());
        String effectivePrice = Money.format(ProductCatalogService.effectivePrice(product, variant));
        AdminProductDetailResponse.AdminInventorySnapshot inventorySnapshot = snapshot == null
                ? new AdminProductDetailResponse.AdminInventorySnapshot(0, 0, 0, 0, true, 0)
                : new AdminProductDetailResponse.AdminInventorySnapshot(
                        snapshot.quantityOnHand(),
                        snapshot.quantityReserved(),
                        snapshot.availableQuantity(),
                        snapshot.lowStockThreshold(),
                        snapshot.lowStock(),
                        snapshot.version());
        return new AdminProductDetailResponse.AdminVariantResponse(
                variant.getId(),
                productColor == null ? variant.getProductColorId() : productColor.getId(),
                variant.getSizeId(),
                size == null ? null : size.getCode(),
                size == null ? null : size.getLabel(),
                variant.getSku(),
                priceOverride,
                effectivePrice,
                variant.isActive(),
                variant.getVersion(),
                inventorySnapshot);
    }

    private static AdminProductDetailResponse.AdminProductColorResponse toColorResponse(
            ProductColorEntity pc, ColorEntity color) {
        return new AdminProductDetailResponse.AdminProductColorResponse(
                pc.getId(),
                pc.getColorId(),
                color == null ? null : color.getName(),
                color == null ? null : color.getSlug(),
                color == null ? null : color.getHexCode(),
                pc.getDisplayOrder(),
                pc.isActive());
    }

    private ProductEntity requireProduct(Long id) {
        return productRepository.findById(id).orElseThrow(() -> resourceNotFound("The product does not exist."));
    }

    private CategoryEntity requireCategory(Long id) {
        if (id == null) {
            throw validation("categoryId", "categoryId is required.");
        }
        return categoryRepository.findById(id).orElseThrow(() -> resourceNotFound("The category does not exist."));
    }

    private static String escapeLike(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private void deleteStoredFilesAfterCommit(List<String> keys) {
        if (keys.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            keys.forEach(this::safeDelete);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                keys.forEach(AdminProductService.this::safeDelete);
            }
        });
    }

    private void safeDelete(String key) {
        try {
            storagePort.delete(key);
        } catch (RuntimeException ignored) {
            // Best-effort removal of the stored object after metadata is gone.
        }
    }

    private void deleteOnRollback(String key) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    try {
                        storagePort.delete(key);
                    } catch (RuntimeException ignored) {
                        // Best-effort cleanup of an orphaned object.
                    }
                }
            }
        });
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

    private static ApiException slugTaken() {
        return new ApiException(
                HttpStatus.CONFLICT, "SLUG_TAKEN", "Slug taken", "A product with this slug already exists.");
    }

    private static ApiException skuTaken() {
        return new ApiException(
                HttpStatus.CONFLICT, SKU_TAKEN, "SKU taken", "A variant with this SKU already exists.");
    }

    private static ApiException staleResource() {
        return new ApiException(
                HttpStatus.CONFLICT,
                "STALE_RESOURCE",
                "Stale resource",
                "The resource was modified by someone else; reload and try again.");
    }

    private static ApiException inUse(String detail) {
        return new ApiException(HttpStatus.CONFLICT, "RESOURCE_IN_USE", "Resource in use", detail);
    }
}

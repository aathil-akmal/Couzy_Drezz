package com.couzydrezz.catalog.service;

import com.couzydrezz.catalog.dto.CatalogFiltersResponse;
import com.couzydrezz.catalog.dto.ProductCardResponse;
import com.couzydrezz.catalog.dto.ProductDetailResponse;
import com.couzydrezz.catalog.entity.CategoryEntity;
import com.couzydrezz.catalog.entity.ColorEntity;
import com.couzydrezz.catalog.entity.ProductColorEntity;
import com.couzydrezz.catalog.entity.ProductEntity;
import com.couzydrezz.catalog.entity.ProductImageEntity;
import com.couzydrezz.catalog.entity.ProductVariantEntity;
import com.couzydrezz.catalog.entity.SizeEntity;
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
import com.couzydrezz.storage.MediaUrlResolver;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Public catalog reads: filters, listing and product detail (Section 7.4). */
@Service
public class ProductCatalogService {

    private static final Set<String> SORTS = Set.of("newest", "price_asc", "price_desc", "rating", "featured");

    private final ProductRepository productRepository;
    private final ProductColorRepository productColorRepository;
    private final ProductVariantRepository variantRepository;
    private final ProductImageRepository imageRepository;
    private final ColorRepository colorRepository;
    private final SizeRepository sizeRepository;
    private final CategoryService categoryService;
    private final InventoryService inventoryService;
    private final MediaUrlResolver mediaUrlResolver;
    private final ProductQueryRepository queryRepository;

    public ProductCatalogService(
            ProductRepository productRepository,
            ProductColorRepository productColorRepository,
            ProductVariantRepository variantRepository,
            ProductImageRepository imageRepository,
            ColorRepository colorRepository,
            SizeRepository sizeRepository,
            CategoryService categoryService,
            InventoryService inventoryService,
            MediaUrlResolver mediaUrlResolver,
            ProductQueryRepository queryRepository) {
        this.productRepository = productRepository;
        this.productColorRepository = productColorRepository;
        this.variantRepository = variantRepository;
        this.imageRepository = imageRepository;
        this.colorRepository = colorRepository;
        this.sizeRepository = sizeRepository;
        this.categoryService = categoryService;
        this.inventoryService = inventoryService;
        this.mediaUrlResolver = mediaUrlResolver;
        this.queryRepository = queryRepository;
    }

    @Transactional(readOnly = true)
    public CatalogFiltersResponse filters() {
        List<CatalogFiltersResponse.ColorFilterOption> colors = colorRepository
                .findByActiveTrueOrderByNameAscIdAsc()
                .stream()
                .map(c -> new CatalogFiltersResponse.ColorFilterOption(
                        c.getId(), c.getName(), c.getSlug(), c.getHexCode()))
                .toList();
        List<CatalogFiltersResponse.SizeFilterOption> sizes = sizeRepository
                .findByActiveTrueOrderByDisplayOrderAscLabelAscIdAsc()
                .stream()
                .map(s -> new CatalogFiltersResponse.SizeFilterOption(s.getId(), s.getCode(), s.getLabel()))
                .toList();
        return new CatalogFiltersResponse(colors, sizes);
    }

    @Transactional(readOnly = true)
    public PageResponse<ProductCardResponse> listProducts(
            String category,
            String q,
            String color,
            String size,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            String sort,
            int page,
            int pageSize) {
        if (page < 1) {
            throw validation("page", "Page must be 1 or greater.");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw validation("pageSize", "Page size must be between 1 and 100.");
        }
        if (minPrice != null && minPrice.signum() < 0) {
            throw validation("minPrice", "minPrice must not be negative.");
        }
        if (maxPrice != null && maxPrice.signum() < 0) {
            throw validation("maxPrice", "maxPrice must not be negative.");
        }
        String normalizedSort = sort == null || sort.isBlank() ? "newest" : sort.trim();
        if (!SORTS.contains(normalizedSort)) {
            throw validation("sort", "sort must be one of newest, price_asc, price_desc, rating, featured.");
        }

        Map<Long, CategoryEntity> visibleCategories = categoryService.publiclyVisibleCategories();
        List<Long> allowedIds = new ArrayList<>(visibleCategories.keySet());
        if (allowedIds.isEmpty()) {
            return PageResponse.of(List.of(), page, pageSize, 0);
        }
        List<Long> filterCategoryIds = null;
        if (category != null && !category.isBlank()) {
            CategoryEntity selected = categoryService
                    .findPublicBySlug(category.trim(), visibleCategories)
                    .orElseThrow(ProductCatalogService::categoryNotFound);
            filterCategoryIds = categoryService.descendantIds(selected.getId(), visibleCategories);
            if (filterCategoryIds.isEmpty()) {
                return PageResponse.of(List.of(), page, pageSize, 0);
            }
        }
        String normalizedQ = q == null || q.isBlank() ? null : q.trim();
        String normalizedColor = color == null || color.isBlank() ? null : color.trim();
        String normalizedSize = size == null || size.isBlank() ? null : size.trim();

        ProductQueryRepository.Criteria criteria = new ProductQueryRepository.Criteria(
                allowedIds,
                filterCategoryIds,
                normalizedQ,
                normalizedColor,
                normalizedSize,
                minPrice,
                maxPrice,
                normalizedSort,
                page,
                pageSize);
        Page<ProductEntity> products = queryRepository.search(criteria);
        List<ProductCardResponse> cards = toCards(products.getContent());
        return PageResponse.of(cards, page, pageSize, products.getTotalElements());
    }

    @Transactional(readOnly = true)
    public ProductDetailResponse productDetail(String slug) {
        ProductEntity product = productRepository.findBySlug(slug).orElseThrow(ProductCatalogService::productNotFound);
        if (!ProductEntity.STATUS_ACTIVE.equals(product.getStatus())) {
            throw productNotFound();
        }
        Map<Long, CategoryEntity> visibleCategories = categoryService.publiclyVisibleCategories();
        CategoryEntity category = visibleCategories.get(product.getCategoryId());
        if (category == null) {
            throw productNotFound();
        }
        List<ProductImageEntity> images = imageRepository.findByProductIdOrderByDisplayOrderAscIdAsc(product.getId());
        List<ProductImageEntity> orderedImages = images.stream()
                .sorted(Comparator.comparingInt(ProductImageEntity::getDisplayOrder).thenComparing(ProductImageEntity::getId))
                .toList();
        List<ProductImageEntity> primaryFirst = new ArrayList<>(orderedImages);
        primaryFirst.sort(Comparator
                .comparing((ProductImageEntity image) -> !image.isPrimary())
                .thenComparingInt(ProductImageEntity::getDisplayOrder)
                .thenComparing(ProductImageEntity::getId));

        List<ProductColorEntity> productColors =
                productColorRepository.findByProductIdOrderByDisplayOrderAscIdAsc(product.getId());
        Set<Long> colorIds = productColors.stream().map(ProductColorEntity::getColorId).collect(Collectors.toSet());
        Map<Long, ColorEntity> colors = colorRepository.findAllById(colorIds).stream()
                .collect(Collectors.toMap(ColorEntity::getId, Function.identity()));
        List<ProductColorEntity> activeColors = productColors.stream()
                .filter(ProductColorEntity::isActive)
                .filter(pc -> colors.containsKey(pc.getColorId()) && colors.get(pc.getColorId()).isActive())
                .toList();
        Set<Long> activeColorProductColorIds = activeColors.stream()
                .map(ProductColorEntity::getId)
                .collect(Collectors.toSet());
        List<ProductVariantEntity> variants = activeColorProductColorIds.isEmpty()
                ? List.of()
                : variantRepository.findByProductColorIdInOrderByIdAsc(activeColorProductColorIds);
        Set<Long> sizeIds = variants.stream().map(ProductVariantEntity::getSizeId).collect(Collectors.toSet());
        Map<Long, SizeEntity> sizes = sizeRepository.findAllById(sizeIds).stream()
                .collect(Collectors.toMap(SizeEntity::getId, Function.identity()));
        List<ProductVariantEntity> activeVariants = variants.stream()
                .filter(ProductVariantEntity::isActive)
                .filter(v -> sizes.containsKey(v.getSizeId()) && sizes.get(v.getSizeId()).isActive())
                .toList();
        List<Long> variantIds = activeVariants.stream().map(ProductVariantEntity::getId).toList();
        Map<Long, InventorySnapshot> inventory = variantIds.isEmpty()
                ? Map.of()
                : inventoryService.findSnapshots(variantIds);
        Map<Long, List<ProductVariantEntity>> variantsByColor = activeVariants.stream()
                .collect(Collectors.groupingBy(ProductVariantEntity::getProductColorId));

        List<ProductDetailResponse.ProductImageResponse> imageResponses = primaryFirst.stream()
                .map(image -> new ProductDetailResponse.ProductImageResponse(
                        image.getId(),
                        mediaUrlResolver.resolve(image.getStorageKey()),
                        image.getAltText(),
                        image.getProductColorId(),
                        image.getDisplayOrder(),
                        image.isPrimary()))
                .toList();

        List<Long> globalImageIds = primaryFirst.stream()
                .filter(image -> image.getProductColorId() == null)
                .map(ProductImageEntity::getId)
                .toList();
        Map<Long, List<Long>> imagesByColor = new HashMap<>();
        for (ProductImageEntity image : primaryFirst) {
            if (image.getProductColorId() != null) {
                imagesByColor
                        .computeIfAbsent(image.getProductColorId(), key -> new ArrayList<>())
                        .add(image.getId());
            }
        }

        List<ProductDetailResponse.ProductColorOption> colorResponses = new ArrayList<>();
        for (ProductColorEntity productColor : activeColors) {
            ColorEntity color = colors.get(productColor.getColorId());
            List<Long> gallery = imagesByColor.getOrDefault(productColor.getId(), List.of());
            if (gallery.isEmpty()) {
                gallery = globalImageIds;
            }
            if (gallery.isEmpty() && !primaryFirst.isEmpty()) {
                gallery = List.of(primaryFirst.getFirst().getId());
            }
            List<ProductDetailResponse.ProductSizeOption> sizeOptions = new ArrayList<>();
            List<ProductVariantEntity> colorVariants = new ArrayList<>(
                    variantsByColor.getOrDefault(productColor.getId(), List.of()));
            colorVariants.sort(Comparator
                    .comparingInt((ProductVariantEntity v) -> sizes.get(v.getSizeId()).getDisplayOrder())
                    .thenComparing(v -> sizes.get(v.getSizeId()).getId()));
            for (ProductVariantEntity variant : colorVariants) {
                SizeEntity size = sizes.get(variant.getSizeId());
                InventorySnapshot snapshot = inventory.get(variant.getId());
                int available = snapshot == null ? 0 : snapshot.availableQuantity();
                int threshold = snapshot == null ? 0 : snapshot.lowStockThreshold();
                boolean inStock = available > 0;
                BigDecimal effective = effectivePrice(product, variant);
                sizeOptions.add(new ProductDetailResponse.ProductSizeOption(
                        size.getId(),
                        size.getCode(),
                        size.getLabel(),
                        variant.getId(),
                        variant.getSku(),
                        Money.format(effective),
                        available,
                        inStock,
                        threshold,
                        inStock && available <= threshold));
            }
            colorResponses.add(new ProductDetailResponse.ProductColorOption(
                    productColor.getId(),
                    color.getId(),
                    color.getName(),
                    color.getSlug(),
                    color.getHexCode(),
                    List.copyOf(gallery),
                    sizeOptions));
        }

        List<Long> galleryIds = new ArrayList<>();
        for (ProductDetailResponse.ProductColorOption option : colorResponses) {
            for (Long imageId : option.galleryImageIds()) {
                if (!galleryIds.contains(imageId)) {
                    galleryIds.add(imageId);
                }
            }
        }
        if (galleryIds.isEmpty()) {
            galleryIds.addAll(primaryFirst.stream().map(ProductImageEntity::getId).toList());
        }
        List<ProductDetailResponse.ProductImageResponse> orderedImagesForResponse = new ArrayList<>();
        for (Long imageId : galleryIds) {
            imageResponses.stream().filter(image -> image.id().equals(imageId)).findFirst().ifPresent(orderedImagesForResponse::add);
        }
        for (ProductDetailResponse.ProductImageResponse image : imageResponses) {
            if (!orderedImagesForResponse.contains(image)) {
                orderedImagesForResponse.add(image);
            }
        }

        return new ProductDetailResponse(
                product.getId(),
                product.getName(),
                product.getSlug(),
                product.getShortDescription(),
                product.getDescription(),
                Money.format(product.getBasePrice()),
                product.getCurrency(),
                new ProductDetailResponse.CategorySummary(category.getId(), category.getName(), category.getSlug()),
                product.getRatingAverage(),
                product.getReviewCount(),
                product.isFeatured(),
                orderedImagesForResponse,
                colorResponses);
    }

    private List<ProductCardResponse> toCards(List<ProductEntity> products) {
        if (products.isEmpty()) {
            return List.of();
        }
        List<Long> productIds = products.stream().map(ProductEntity::getId).toList();
        List<ProductColorEntity> productColors =
                productColorRepository.findByProductIdInOrderByProductIdAscDisplayOrderAscIdAsc(productIds);
        Set<Long> colorIds = productColors.stream().map(ProductColorEntity::getColorId).collect(Collectors.toSet());
        Map<Long, ColorEntity> colors = colorRepository.findAllById(colorIds).stream()
                .collect(Collectors.toMap(ColorEntity::getId, Function.identity()));
        Set<Long> activeProductColorIds = productColors.stream()
                .filter(ProductColorEntity::isActive)
                .filter(pc -> colors.containsKey(pc.getColorId()) && colors.get(pc.getColorId()).isActive())
                .map(ProductColorEntity::getId)
                .collect(Collectors.toSet());
        List<ProductVariantEntity> allVariants = activeProductColorIds.isEmpty()
                ? List.of()
                : variantRepository.findByProductColorIdInOrderByIdAsc(activeProductColorIds);
        Set<Long> sizeIds = allVariants.stream().map(ProductVariantEntity::getSizeId).collect(Collectors.toSet());
        Map<Long, SizeEntity> sizes = sizeRepository.findAllById(sizeIds).stream()
                .collect(Collectors.toMap(SizeEntity::getId, Function.identity()));
        List<ProductVariantEntity> activeVariants = allVariants.stream()
                .filter(ProductVariantEntity::isActive)
                .filter(v -> sizes.containsKey(v.getSizeId()) && sizes.get(v.getSizeId()).isActive())
                .toList();
        Set<Long> activeVariantIds = activeVariants.stream().map(ProductVariantEntity::getId).collect(Collectors.toSet());
        Map<Long, InventorySnapshot> inventory = activeVariants.isEmpty()
                ? Map.of()
                : inventoryService.findSnapshots(activeVariants.stream().map(ProductVariantEntity::getId).toList());
        Map<Long, ProductColorEntity> productColorById = productColors.stream()
                .collect(Collectors.toMap(ProductColorEntity::getId, Function.identity()));
        Map<Long, List<ProductImageEntity>> imagesByProduct = imageRepository
                .findByProductIdInOrderByProductIdAscDisplayOrderAscIdAsc(productIds)
                .stream()
                .collect(Collectors.groupingBy(ProductImageEntity::getProductId));

        Map<Long, List<ProductColorEntity>> colorsByProduct = new LinkedHashMap<>();
        for (ProductColorEntity pc : productColors) {
            colorsByProduct.computeIfAbsent(pc.getProductId(), key -> new ArrayList<>()).add(pc);
        }
        Map<Long, List<ProductVariantEntity>> variantsByProduct = new HashMap<>();
        for (ProductVariantEntity variant : activeVariants) {
            ProductColorEntity pc = productColorById.get(variant.getProductColorId());
            if (pc != null) {
                variantsByProduct
                        .computeIfAbsent(pc.getProductId(), key -> new ArrayList<>())
                        .add(variant);
            }
        }

        List<ProductCardResponse> cards = new ArrayList<>();
        for (ProductEntity product : products) {
            List<ProductColorEntity> pcs = colorsByProduct.getOrDefault(product.getId(), List.of());
            List<ProductColorResponseHolder> swatches = new ArrayList<>();
            Set<Long> seenColorIds = new HashSet<>();
            for (ProductColorEntity pc : pcs) {
                if (!pc.isActive() || !activeProductColorIds.contains(pc.getId())) {
                    continue;
                }
                ColorEntity color = colors.get(pc.getColorId());
                if (color == null || !seenColorIds.add(color.getId())) {
                    continue;
                }
                swatches.add(new ProductColorResponseHolder(color));
            }
            List<ProductVariantEntity> productVariants = variantsByProduct.getOrDefault(product.getId(), List.of());
            BigDecimal priceFrom = null;
            boolean inStock = false;
            for (ProductVariantEntity variant : productVariants) {
                BigDecimal effective = effectivePrice(product, variant);
                if (priceFrom == null || effective.compareTo(priceFrom) < 0) {
                    priceFrom = effective;
                }
                InventorySnapshot snapshot = inventory.get(variant.getId());
                if (snapshot != null && snapshot.availableQuantity() > 0) {
                    inStock = true;
                }
            }
            if (priceFrom == null) {
                priceFrom = product.getBasePrice();
            }
            List<ProductImageEntity> images = new ArrayList<>(imagesByProduct.getOrDefault(product.getId(), List.of()));
            images.sort(Comparator.comparingInt(ProductImageEntity::getDisplayOrder).thenComparing(ProductImageEntity::getId));
            ProductImageEntity primary = images.stream()
                    .filter(ProductImageEntity::isPrimary)
                    .findFirst()
                    .orElse(images.isEmpty() ? null : images.getFirst());
            ProductImageEntity hover = null;
            for (ProductImageEntity image : images) {
                if (primary == null || !image.getId().equals(primary.getId())) {
                    hover = image;
                    break;
                }
            }
            List<ProductCardResponse.ProductColorSwatch> swatchResponses = swatches.stream()
                    .map(holder -> new ProductCardResponse.ProductColorSwatch(
                            holder.color().getId(),
                            holder.color().getName(),
                            holder.color().getSlug(),
                            holder.color().getHexCode()))
                    .toList();
            cards.add(new ProductCardResponse(
                    product.getId(),
                    product.getName(),
                    product.getSlug(),
                    Money.format(product.getBasePrice()),
                    product.getCurrency(),
                    Money.format(priceFrom),
                    primary == null ? null : mediaUrlResolver.resolve(primary.getStorageKey()),
                    primary == null ? null : primary.getAltText(),
                    hover == null ? null : mediaUrlResolver.resolve(hover.getStorageKey()),
                    hover == null ? null : hover.getAltText(),
                    swatchResponses,
                    product.getRatingAverage(),
                    product.getReviewCount(),
                    inStock,
                    product.isFeatured()));
        }
        return cards;
    }

    private record ProductColorResponseHolder(ColorEntity color) {}

    static BigDecimal effectivePrice(ProductEntity product, ProductVariantEntity variant) {
        return variant.getPriceOverride() != null ? variant.getPriceOverride() : product.getBasePrice();
    }

    private static ApiException validation(String field, String message) {
        return new ApiException(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Validation failed",
                "One or more parameters are invalid.",
                List.of(new FieldViolation(field, message)));
    }

    private static ApiException productNotFound() {
        return new ApiException(
                HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND", "Product not found", "The requested product is not available.");
    }

    private static ApiException categoryNotFound() {
        return new ApiException(
                HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Resource not found", "The requested category does not exist.");
    }
}

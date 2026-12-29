package com.couzydrezz.catalog.service;

import com.couzydrezz.catalog.api.CatalogVariantLookup;
import com.couzydrezz.catalog.api.VariantDetail;
import com.couzydrezz.catalog.api.VariantSummary;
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
import com.couzydrezz.storage.MediaUrlResolver;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Implementation of the catalog lookup port used by inventory, cart and order (Section 3). */
@Service
public class CatalogVariantLookupImpl implements CatalogVariantLookup {

    private final ProductVariantRepository variantRepository;
    private final ProductColorRepository productColorRepository;
    private final ProductRepository productRepository;
    private final ColorRepository colorRepository;
    private final SizeRepository sizeRepository;
    private final ProductImageRepository imageRepository;
    private final MediaUrlResolver mediaUrlResolver;

    public CatalogVariantLookupImpl(
            ProductVariantRepository variantRepository,
            ProductColorRepository productColorRepository,
            ProductRepository productRepository,
            ColorRepository colorRepository,
            SizeRepository sizeRepository,
            ProductImageRepository imageRepository,
            MediaUrlResolver mediaUrlResolver) {
        this.variantRepository = variantRepository;
        this.productColorRepository = productColorRepository;
        this.productRepository = productRepository;
        this.colorRepository = colorRepository;
        this.sizeRepository = sizeRepository;
        this.imageRepository = imageRepository;
        this.mediaUrlResolver = mediaUrlResolver;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> findVariantIdsMatching(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String escaped = query.trim()
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
        return variantRepository.findIdsMatching("%" + escaped + "%");
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, VariantSummary> findVariantSummaries(Collection<Long> variantIds) {
        Map<Long, LookupBundle> bundles = loadBundles(variantIds);
        Map<Long, VariantSummary> result = new LinkedHashMap<>();
        for (Long variantId : bundles.keySet()) {
            LookupBundle bundle = bundles.get(variantId);
            result.put(
                    variantId,
                    new VariantSummary(
                            variantId,
                            bundle.product() == null ? 0L : bundle.product().getId(),
                            bundle.product() == null ? null : bundle.product().getName(),
                            bundle.product() == null ? null : bundle.product().getSlug(),
                            bundle.variant().getSku(),
                            bundle.color() == null ? null : bundle.color().getName(),
                            bundle.size() == null ? null : bundle.size().getLabel(),
                            bundle.variant().isActive()));
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, VariantDetail> findVariantDetails(Collection<Long> variantIds) {
        Map<Long, LookupBundle> bundles = loadBundles(variantIds);
        Map<Long, String> images = loadPrimaryImageUrls(bundles.values());
        Map<Long, VariantDetail> result = new LinkedHashMap<>();
        for (Map.Entry<Long, LookupBundle> entry : bundles.entrySet()) {
            LookupBundle bundle = entry.getValue();
            ProductEntity product = bundle.product();
            ProductColorEntity productColor = bundle.productColor();
            ProductVariantEntity variant = bundle.variant();
            BigDecimal base = product == null ? BigDecimal.ZERO : product.getBasePrice();
            BigDecimal price = variant.getPriceOverride() != null ? variant.getPriceOverride() : base;
            price = price.setScale(2, RoundingMode.HALF_UP);
            result.put(
                    entry.getKey(),
                    new VariantDetail(
                            entry.getKey(),
                            product == null ? 0L : product.getId(),
                            product == null ? "" : product.getName(),
                            product == null ? "" : product.getSlug(),
                            variant.getSku(),
                            bundle.color() == null ? "" : bundle.color().getName(),
                            bundle.size() == null ? "" : bundle.size().getLabel(),
                            product == null ? null : images.get(product.getId()),
                            price,
                            product == null ? "LKR" : product.getCurrency(),
                            variant.isActive(),
                            productColor != null && productColor.isActive(),
                            bundle.size() != null && bundle.size().isActive(),
                            product != null && ProductEntity.STATUS_ACTIVE.equals(product.getStatus())));
        }
        return result;
    }

    private Map<Long, LookupBundle> loadBundles(Collection<Long> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) {
            return Map.of();
        }
        Set<Long> requested = new HashSet<>(variantIds);
        List<ProductVariantEntity> variants = variantRepository.findAllById(requested);
        if (variants.isEmpty()) {
            return Map.of();
        }
        Set<Long> productColorIds = variants.stream()
                .map(ProductVariantEntity::getProductColorId)
                .collect(Collectors.toSet());
        Map<Long, ProductColorEntity> productColors = productColorRepository.findAllById(productColorIds).stream()
                .collect(Collectors.toMap(ProductColorEntity::getId, Function.identity()));
        Set<Long> productIds = productColors.values().stream()
                .map(ProductColorEntity::getProductId)
                .collect(Collectors.toSet());
        Map<Long, ProductEntity> products = productRepository.findAllById(productIds).stream()
                .collect(Collectors.toMap(ProductEntity::getId, Function.identity()));
        Set<Long> colorIds = productColors.values().stream()
                .map(ProductColorEntity::getColorId)
                .collect(Collectors.toSet());
        Map<Long, ColorEntity> colors = colorRepository.findAllById(colorIds).stream()
                .collect(Collectors.toMap(ColorEntity::getId, Function.identity()));
        Set<Long> sizeIds = variants.stream()
                .map(ProductVariantEntity::getSizeId)
                .collect(Collectors.toSet());
        Map<Long, SizeEntity> sizes = sizeRepository.findAllById(sizeIds).stream()
                .collect(Collectors.toMap(SizeEntity::getId, Function.identity()));

        Map<Long, LookupBundle> bundles = new LinkedHashMap<>();
        for (ProductVariantEntity variant : variants) {
            ProductColorEntity productColor = productColors.get(variant.getProductColorId());
            ProductEntity product = productColor == null ? null : products.get(productColor.getProductId());
            ColorEntity color = productColor == null ? null : colors.get(productColor.getColorId());
            SizeEntity size = sizes.get(variant.getSizeId());
            bundles.put(variant.getId(), new LookupBundle(variant, productColor, product, color, size));
        }
        return bundles;
    }

    private Map<Long, String> loadPrimaryImageUrls(Collection<LookupBundle> bundles) {
        Set<Long> productIds = bundles.stream()
                .map(LookupBundle::product)
                .filter(product -> product != null)
                .map(ProductEntity::getId)
                .collect(Collectors.toSet());
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, ProductImageEntity> chosen = new HashMap<>();
        for (ProductImageEntity image : imageRepository
                .findByProductIdInOrderByProductIdAscDisplayOrderAscIdAsc(productIds)) {
            ProductImageEntity current = chosen.get(image.getProductId());
            if (current == null || (image.isPrimary() && !current.isPrimary())) {
                chosen.put(image.getProductId(), image);
            }
        }
        Map<Long, String> urls = new HashMap<>();
        for (Map.Entry<Long, ProductImageEntity> entry : chosen.entrySet()) {
            urls.put(entry.getKey(), mediaUrlResolver.resolve(entry.getValue().getStorageKey()));
        }
        return urls;
    }

    private record LookupBundle(
            ProductVariantEntity variant,
            ProductColorEntity productColor,
            ProductEntity product,
            ColorEntity color,
            SizeEntity size) {}
}

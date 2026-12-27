package com.couzydrezz.catalog.service;

import com.couzydrezz.catalog.api.CatalogVariantLookup;
import com.couzydrezz.catalog.api.VariantSummary;
import com.couzydrezz.catalog.entity.ColorEntity;
import com.couzydrezz.catalog.entity.ProductColorEntity;
import com.couzydrezz.catalog.entity.ProductEntity;
import com.couzydrezz.catalog.entity.ProductVariantEntity;
import com.couzydrezz.catalog.entity.SizeEntity;
import com.couzydrezz.catalog.repository.ColorRepository;
import com.couzydrezz.catalog.repository.ProductColorRepository;
import com.couzydrezz.catalog.repository.ProductRepository;
import com.couzydrezz.catalog.repository.ProductVariantRepository;
import com.couzydrezz.catalog.repository.SizeRepository;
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

/** Implementation of the catalog lookup port used by inventory (Section 3). */
@Service
public class CatalogVariantLookupImpl implements CatalogVariantLookup {

    private final ProductVariantRepository variantRepository;
    private final ProductColorRepository productColorRepository;
    private final ProductRepository productRepository;
    private final ColorRepository colorRepository;
    private final SizeRepository sizeRepository;

    public CatalogVariantLookupImpl(
            ProductVariantRepository variantRepository,
            ProductColorRepository productColorRepository,
            ProductRepository productRepository,
            ColorRepository colorRepository,
            SizeRepository sizeRepository) {
        this.variantRepository = variantRepository;
        this.productColorRepository = productColorRepository;
        this.productRepository = productRepository;
        this.colorRepository = colorRepository;
        this.sizeRepository = sizeRepository;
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

        Map<Long, VariantSummary> result = new LinkedHashMap<>();
        for (ProductVariantEntity variant : variants) {
            ProductColorEntity productColor = productColors.get(variant.getProductColorId());
            ProductEntity product = productColor == null ? null : products.get(productColor.getProductId());
            ColorEntity color = productColor == null ? null : colors.get(productColor.getColorId());
            SizeEntity size = sizes.get(variant.getSizeId());
            result.put(
                    variant.getId(),
                    new VariantSummary(
                            variant.getId(),
                            product == null ? 0L : product.getId(),
                            product == null ? null : product.getName(),
                            product == null ? null : product.getSlug(),
                            variant.getSku(),
                            color == null ? null : color.getName(),
                            size == null ? null : size.getLabel(),
                            variant.isActive()));
        }
        return result;
    }
}

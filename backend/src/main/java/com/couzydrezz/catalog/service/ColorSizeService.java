package com.couzydrezz.catalog.service;

import com.couzydrezz.catalog.dto.AdminColorResponse;
import com.couzydrezz.catalog.dto.AdminSizeResponse;
import com.couzydrezz.catalog.dto.ColorRequest;
import com.couzydrezz.catalog.dto.SizeRequest;
import com.couzydrezz.catalog.dto.SizeUpdateRequest;
import com.couzydrezz.catalog.entity.ColorEntity;
import com.couzydrezz.catalog.entity.SizeEntity;
import com.couzydrezz.catalog.repository.ColorRepository;
import com.couzydrezz.catalog.repository.ProductColorRepository;
import com.couzydrezz.catalog.repository.ProductVariantRepository;
import com.couzydrezz.catalog.repository.SizeRepository;
import com.couzydrezz.common.exception.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Admin colour and size dictionaries (Section 7.10). */
@Service
public class ColorSizeService {

    private final ColorRepository colorRepository;
    private final SizeRepository sizeRepository;
    private final ProductColorRepository productColorRepository;
    private final ProductVariantRepository productVariantRepository;
    private final Clock clock;

    public ColorSizeService(
            ColorRepository colorRepository,
            SizeRepository sizeRepository,
            ProductColorRepository productColorRepository,
            ProductVariantRepository productVariantRepository,
            Clock clock) {
        this.colorRepository = colorRepository;
        this.sizeRepository = sizeRepository;
        this.productColorRepository = productColorRepository;
        this.productVariantRepository = productVariantRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<AdminColorResponse> listColors() {
        return colorRepository.findAllByOrderByNameAscIdAsc().stream()
                .map(ColorSizeService::toColorResponse)
                .toList();
    }

    @Transactional
    public AdminColorResponse createColor(ColorRequest request) {
        if (colorRepository.existsBySlug(request.slug())) {
            throw slugTaken();
        }
        ColorEntity color = new ColorEntity(
                request.name().trim(),
                request.slug(),
                request.hexCode().toUpperCase(Locale.ROOT),
                clock.instant());
        if (request.isActive() != null) {
            color.setActive(request.isActive());
        }
        return toColorResponse(colorRepository.saveAndFlush(color));
    }

    @Transactional
    public AdminColorResponse updateColor(Long id, ColorRequest request) {
        ColorEntity color = colorRepository.findById(id).orElseThrow(ColorSizeService::colorNotFound);
        if (colorRepository.existsBySlugAndIdNot(request.slug(), id)) {
            throw slugTaken();
        }
        color.setName(request.name().trim());
        color.setSlug(request.slug());
        color.setHexCode(request.hexCode().toUpperCase(Locale.ROOT));
        if (request.isActive() != null) {
            color.setActive(request.isActive());
        }
        color.touch(clock.instant());
        return toColorResponse(colorRepository.saveAndFlush(color));
    }

    @Transactional
    public void deleteColor(Long id) {
        ColorEntity color = colorRepository.findById(id).orElseThrow(ColorSizeService::colorNotFound);
        if (productColorRepository.existsByColorId(id)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESOURCE_IN_USE",
                    "Resource in use",
                    "The colour is referenced by one or more products; deactivate it instead.");
        }
        colorRepository.delete(color);
    }

    @Transactional(readOnly = true)
    public List<AdminSizeResponse> listSizes() {
        return sizeRepository.findAllByOrderByDisplayOrderAscLabelAscIdAsc().stream()
                .map(ColorSizeService::toSizeResponse)
                .toList();
    }

    @Transactional
    public AdminSizeResponse createSize(SizeRequest request) {
        String code = request.code().trim();
        if (sizeRepository.existsByCode(code)) {
            throw sizeCodeTaken();
        }
        SizeEntity size = new SizeEntity(
                code, request.label().trim(), request.displayOrder() == null ? 0 : request.displayOrder(), clock.instant());
        if (request.isActive() != null) {
            size.setActive(request.isActive());
        }
        return toSizeResponse(sizeRepository.saveAndFlush(size));
    }

    @Transactional
    public AdminSizeResponse updateSize(Long id, SizeUpdateRequest request) {
        SizeEntity size = sizeRepository.findById(id).orElseThrow(ColorSizeService::sizeNotFound);
        size.setLabel(request.label().trim());
        if (request.displayOrder() != null) {
            size.setDisplayOrder(request.displayOrder());
        }
        if (request.isActive() != null) {
            size.setActive(request.isActive());
        }
        size.touch(clock.instant());
        return toSizeResponse(sizeRepository.saveAndFlush(size));
    }

    @Transactional
    public void deleteSize(Long id) {
        SizeEntity size = sizeRepository.findById(id).orElseThrow(ColorSizeService::sizeNotFound);
        if (productVariantRepository.existsBySizeId(id)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESOURCE_IN_USE",
                    "Resource in use",
                    "The size is referenced by one or more variants; deactivate it instead.");
        }
        sizeRepository.delete(size);
    }

    private static AdminColorResponse toColorResponse(ColorEntity color) {
        return new AdminColorResponse(
                color.getId(), color.getName(), color.getSlug(), color.getHexCode(), color.isActive());
    }

    private static AdminSizeResponse toSizeResponse(SizeEntity size) {
        return new AdminSizeResponse(
                size.getId(), size.getCode(), size.getLabel(), size.getDisplayOrder(), size.isActive());
    }

    private static ApiException slugTaken() {
        return new ApiException(
                HttpStatus.CONFLICT, "SLUG_TAKEN", "Slug taken", "A colour with this slug already exists.");
    }

    private static ApiException sizeCodeTaken() {
        return new ApiException(
                HttpStatus.CONFLICT, "SIZE_CODE_TAKEN", "Size code taken", "A size with this code already exists.");
    }

    private static ApiException colorNotFound() {
        return new ApiException(
                HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Resource not found", "The colour does not exist.");
    }

    private static ApiException sizeNotFound() {
        return new ApiException(
                HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Resource not found", "The size does not exist.");
    }
}

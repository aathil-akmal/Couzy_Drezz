package com.couzydrezz.catalog.dto;

import java.util.List;

public record CatalogFiltersResponse(List<ColorFilterOption> colors, List<SizeFilterOption> sizes) {

    public record ColorFilterOption(Long id, String name, String slug, String hexCode) {}

    public record SizeFilterOption(Long id, String code, String label) {}
}

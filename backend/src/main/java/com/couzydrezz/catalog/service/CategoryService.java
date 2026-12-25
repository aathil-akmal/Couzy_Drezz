package com.couzydrezz.catalog.service;

import com.couzydrezz.catalog.dto.AdminCategoryNode;
import com.couzydrezz.catalog.dto.CategoryBreadcrumb;
import com.couzydrezz.catalog.dto.CategoryDetailResponse;
import com.couzydrezz.catalog.dto.CategoryRequest;
import com.couzydrezz.catalog.dto.CategoryTreeNode;
import com.couzydrezz.catalog.entity.CategoryEntity;
import com.couzydrezz.catalog.repository.CategoryRepository;
import com.couzydrezz.catalog.repository.ProductRepository;
import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.storage.MediaUrlResolver;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Category tree, public category detail and admin category CRUD (Sections 7.4, 7.10). */
@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final MediaUrlResolver mediaUrlResolver;
    private final Clock clock;

    public CategoryService(
            CategoryRepository categoryRepository,
            ProductRepository productRepository,
            MediaUrlResolver mediaUrlResolver,
            Clock clock) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.mediaUrlResolver = mediaUrlResolver;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<CategoryTreeNode> publicTree() {
        List<CategoryEntity> all = categoryRepository.findAllByOrderByDisplayOrderAscNameAscIdAsc();
        Map<Long, CategoryEntity> activeById = new LinkedHashMap<>();
        for (CategoryEntity category : all) {
            if (category.isActive()) {
                activeById.put(category.getId(), category);
            }
        }
        Map<Long, List<CategoryEntity>> byParent = groupByParent(new ArrayList<>(activeById.values()));
        List<CategoryTreeNode> roots = new ArrayList<>();
        for (CategoryEntity category : activeById.values()) {
            if (category.getParentId() == null) {
                roots.add(toPublicNode(category, byParent, new HashSet<>()));
            }
        }
        return roots;
    }

    @Transactional(readOnly = true)
    public CategoryDetailResponse publicDetail(String slug) {
        List<CategoryEntity> all = categoryRepository.findAllByOrderByDisplayOrderAscNameAscIdAsc();
        Map<Long, CategoryEntity> byId = new HashMap<>();
        for (CategoryEntity category : all) {
            byId.put(category.getId(), category);
        }
        CategoryEntity category = all.stream()
                .filter(c -> c.getSlug().equals(slug))
                .findFirst()
                .orElseThrow(CategoryService::categoryNotFound);
        if (!isPubliclyActive(category, byId)) {
            throw categoryNotFound();
        }
        List<CategoryBreadcrumb> breadcrumb = new ArrayList<>();
        CategoryEntity cursor = category;
        Set<Long> seen = new HashSet<>();
        while (cursor != null && seen.add(cursor.getId())) {
            breadcrumb.add(0, new CategoryBreadcrumb(cursor.getId(), cursor.getName(), cursor.getSlug()));
            cursor = cursor.getParentId() == null ? null : byId.get(cursor.getParentId());
        }
        Map<Long, List<CategoryEntity>> byParent = groupByParent(new ArrayList<>(byId.values()));
        List<CategoryTreeNode> children = new ArrayList<>();
        for (CategoryEntity child : byParent.getOrDefault(category.getId(), List.of())) {
            if (child.isActive()) {
                children.add(toPublicNode(child, byParent, new HashSet<>()));
            }
        }
        return new CategoryDetailResponse(
                category.getId(),
                category.getName(),
                category.getSlug(),
                category.getDescription(),
                mediaUrlResolver.resolve(category.getImageKey()),
                category.getDisplayOrder(),
                category.isActive(),
                breadcrumb,
                children);
    }

    /** Returns categories that are active and have only active ancestors. */
    @Transactional(readOnly = true)
    public Map<Long, CategoryEntity> publiclyVisibleCategories() {
        List<CategoryEntity> all = categoryRepository.findAllByOrderByDisplayOrderAscNameAscIdAsc();
        Map<Long, CategoryEntity> byId = new HashMap<>();
        for (CategoryEntity category : all) {
            byId.put(category.getId(), category);
        }
        Map<Long, CategoryEntity> visible = new LinkedHashMap<>();
        for (CategoryEntity category : all) {
            if (isPubliclyActive(category, byId)) {
                visible.put(category.getId(), category);
            }
        }
        return visible;
    }

    public Optional<CategoryEntity> findPublicBySlug(
            String slug, Map<Long, CategoryEntity> visibleCategories) {
        return visibleCategories.values().stream()
                .filter(category -> category.getSlug().equals(slug))
                .findFirst();
    }

    public List<Long> descendantIds(Long rootId, Map<Long, CategoryEntity> visibleCategories) {
        Map<Long, List<Long>> childrenByParent = new HashMap<>();
        for (CategoryEntity category : visibleCategories.values()) {
            if (category.getParentId() != null) {
                childrenByParent
                        .computeIfAbsent(category.getParentId(), key -> new ArrayList<>())
                        .add(category.getId());
            }
        }
        List<Long> result = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        collectDescendants(rootId, childrenByParent, result, seen);
        return result;
    }

    private static void collectDescendants(
            Long id, Map<Long, List<Long>> childrenByParent, List<Long> result, Set<Long> seen) {
        if (!seen.add(id)) {
            return;
        }
        result.add(id);
        for (Long child : childrenByParent.getOrDefault(id, List.of())) {
            collectDescendants(child, childrenByParent, result, seen);
        }
    }

    @Transactional(readOnly = true)
    public List<AdminCategoryNode> adminTree() {
        List<CategoryEntity> all = categoryRepository.findAllByOrderByDisplayOrderAscNameAscIdAsc();
        Map<Long, List<CategoryEntity>> byParent = groupByParent(all);
        List<AdminCategoryNode> roots = new ArrayList<>();
        for (CategoryEntity category : all) {
            if (category.getParentId() == null) {
                roots.add(toAdminNode(category, byParent, new HashSet<>()));
            }
        }
        return roots;
    }

    @Transactional
    public AdminCategoryNode create(CategoryRequest request) {
        if (categoryRepository.existsBySlug(request.slug())) {
            throw slugTaken();
        }
        Long parentId = request.parentId();
        if (parentId != null) {
            requireCategory(parentId);
        }
        Instant now = clock.instant();
        CategoryEntity category = new CategoryEntity(
                parentId,
                request.name().trim(),
                request.slug(),
                trimToNull(request.description()),
                request.displayOrder() == null ? 0 : request.displayOrder(),
                now);
        if (request.isActive() != null) {
            category.setActive(request.isActive());
        }
        CategoryEntity saved = categoryRepository.saveAndFlush(category);
        return toAdminNode(saved, Map.of(), new HashSet<>());
    }

    @Transactional
    public AdminCategoryNode update(Long id, CategoryRequest request) {
        CategoryEntity category = requireCategory(id);
        if (categoryRepository.existsBySlugAndIdNot(request.slug(), id)) {
            throw slugTaken();
        }
        Long parentId = request.parentId();
        if (parentId != null) {
            if (parentId.equals(id)) {
                throw categoryCycle();
            }
            requireCategory(parentId);
            if (isAncestor(id, parentId)) {
                throw categoryCycle();
            }
        }
        category.setName(request.name().trim());
        category.setSlug(request.slug());
        category.setDescription(trimToNull(request.description()));
        category.setParentId(parentId);
        if (request.displayOrder() != null) {
            category.setDisplayOrder(request.displayOrder());
        }
        if (request.isActive() != null) {
            category.setActive(request.isActive());
        }
        category.touch(clock.instant());
        CategoryEntity saved = categoryRepository.saveAndFlush(category);
        return toAdminNode(saved, Map.of(), new HashSet<>());
    }

    @Transactional
    public void delete(Long id) {
        CategoryEntity category = requireCategory(id);
        if (categoryRepository.existsByParentId(id) || productRepository.existsByCategoryId(id)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RESOURCE_IN_USE",
                    "Resource in use",
                    "The category has child categories or products and cannot be deleted.");
        }
        categoryRepository.delete(category);
    }

    private boolean isAncestor(Long candidateId, Long nodeId) {
        Set<Long> seen = new HashSet<>();
        Long cursor = nodeId;
        while (cursor != null && seen.add(cursor)) {
            if (cursor.equals(candidateId)) {
                return true;
            }
            Optional<CategoryEntity> parent = categoryRepository.findById(cursor);
            if (parent.isEmpty()) {
                return false;
            }
            cursor = parent.get().getParentId();
        }
        return false;
    }

    private CategoryEntity requireCategory(Long id) {
        return categoryRepository.findById(id).orElseThrow(CategoryService::categoryNotFound);
    }

    private boolean isPubliclyActive(CategoryEntity category, Map<Long, CategoryEntity> byId) {
        if (!category.isActive()) {
            return false;
        }
        Set<Long> seen = new HashSet<>();
        CategoryEntity cursor = category;
        while (cursor != null && seen.add(cursor.getId())) {
            if (!cursor.isActive()) {
                return false;
            }
            cursor = cursor.getParentId() == null ? null : byId.get(cursor.getParentId());
        }
        return true;
    }

    private CategoryTreeNode toPublicNode(
            CategoryEntity category,
            Map<Long, List<CategoryEntity>> byParent,
            Set<Long> seen) {
        if (!seen.add(category.getId())) {
            return new CategoryTreeNode(
                    category.getId(),
                    category.getName(),
                    category.getSlug(),
                    category.getDescription(),
                    mediaUrlResolver.resolve(category.getImageKey()),
                    category.getDisplayOrder(),
                    category.isActive(),
                    List.of());
        }
        List<CategoryTreeNode> children = new ArrayList<>();
        for (CategoryEntity child : byParent.getOrDefault(category.getId(), List.of())) {
            if (child.isActive()) {
                children.add(toPublicNode(child, byParent, seen));
            }
        }
        return new CategoryTreeNode(
                category.getId(),
                category.getName(),
                category.getSlug(),
                category.getDescription(),
                mediaUrlResolver.resolve(category.getImageKey()),
                category.getDisplayOrder(),
                category.isActive(),
                children);
    }

    private AdminCategoryNode toAdminNode(
            CategoryEntity category,
            Map<Long, List<CategoryEntity>> byParent,
            Set<Long> seen) {
        if (!seen.add(category.getId())) {
            return new AdminCategoryNode(
                    category.getId(),
                    category.getParentId(),
                    category.getName(),
                    category.getSlug(),
                    category.getDescription(),
                    category.getImageKey(),
                    mediaUrlResolver.resolve(category.getImageKey()),
                    category.getDisplayOrder(),
                    category.isActive(),
                    List.of());
        }
        List<AdminCategoryNode> children = new ArrayList<>();
        for (CategoryEntity child : byParent.getOrDefault(category.getId(), List.of())) {
            children.add(toAdminNode(child, byParent, seen));
        }
        return new AdminCategoryNode(
                category.getId(),
                category.getParentId(),
                category.getName(),
                category.getSlug(),
                category.getDescription(),
                category.getImageKey(),
                mediaUrlResolver.resolve(category.getImageKey()),
                category.getDisplayOrder(),
                category.isActive(),
                children);
    }

    private static Map<Long, List<CategoryEntity>> groupByParent(List<CategoryEntity> categories) {
        Map<Long, List<CategoryEntity>> byParent = new HashMap<>();
        for (CategoryEntity category : categories) {
            if (category.getParentId() != null) {
                byParent.computeIfAbsent(category.getParentId(), key -> new ArrayList<>()).add(category);
            }
        }
        return byParent;
    }

    private static ApiException categoryNotFound() {
        return new ApiException(
                HttpStatus.NOT_FOUND,
                "RESOURCE_NOT_FOUND",
                "Resource not found",
                "The requested category does not exist.");
    }

    private static ApiException slugTaken() {
        return new ApiException(
                HttpStatus.CONFLICT, "SLUG_TAKEN", "Slug taken", "A category with this slug already exists.");
    }

    private static ApiException categoryCycle() {
        return new ApiException(
                HttpStatus.CONFLICT,
                "CATEGORY_CYCLE",
                "Category cycle",
                "A category cannot be moved under itself or one of its descendants.");
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

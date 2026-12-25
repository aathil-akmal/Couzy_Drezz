package com.couzydrezz.catalog.service;

import com.couzydrezz.catalog.entity.ProductEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

/**
 * Dynamic native query for the public product listing (Section 7.4). Native
 * SQL is used so the FULLTEXT index on products can be exercised and so the
 * listing stays a fixed number of queries regardless of page size.
 */
@Repository
public class ProductQueryRepository {

    @PersistenceContext
    private EntityManager entityManager;

    public record Criteria(
            List<Long> allowedCategoryIds,
            List<Long> filterCategoryIds,
            String q,
            String colorSlug,
            String sizeCode,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            String sort,
            int page,
            int pageSize) {}

    public Page<ProductEntity> search(Criteria criteria) {
        if (criteria.allowedCategoryIds().isEmpty()) {
            return Page.empty(PageRequest.of(criteria.page() - 1, criteria.pageSize()));
        }
        List<String> predicates = new ArrayList<>();
        predicates.add("p.status = 'ACTIVE'");
        predicates.add("p.category_id in (:allowedCategoryIds)");
        if (criteria.filterCategoryIds() != null) {
            predicates.add("p.category_id in (:filterCategoryIds)");
        }
        if (criteria.q() != null) {
            predicates.add(
                    "MATCH(p.name, p.short_description, p.description) AGAINST (:q IN NATURAL LANGUAGE MODE)");
        }
        if (criteria.colorSlug() != null) {
            predicates.add("EXISTS (SELECT 1 FROM product_colors pc JOIN colors col ON col.id = pc.color_id "
                    + "WHERE pc.product_id = p.id AND pc.is_active = TRUE AND col.is_active = TRUE "
                    + "AND col.slug = :colorSlug)");
        }
        if (criteria.sizeCode() != null) {
            predicates.add("EXISTS (SELECT 1 FROM product_colors pc "
                    + "JOIN product_variants v ON v.product_color_id = pc.id "
                    + "JOIN sizes s ON s.id = v.size_id "
                    + "WHERE pc.product_id = p.id AND pc.is_active = TRUE AND v.is_active = TRUE "
                    + "AND s.is_active = TRUE AND s.code = :sizeCode)");
        }
        if (criteria.minPrice() != null) {
            predicates.add("EXISTS (SELECT 1 FROM product_colors pc "
                    + "JOIN product_variants v ON v.product_color_id = pc.id "
                    + "JOIN sizes s ON s.id = v.size_id "
                    + "WHERE pc.product_id = p.id AND pc.is_active = TRUE AND v.is_active = TRUE "
                    + "AND s.is_active = TRUE AND COALESCE(v.price_override, p.base_price) >= :minPrice)");
        }
        if (criteria.maxPrice() != null) {
            predicates.add("EXISTS (SELECT 1 FROM product_colors pc "
                    + "JOIN product_variants v ON v.product_color_id = pc.id "
                    + "JOIN sizes s ON s.id = v.size_id "
                    + "WHERE pc.product_id = p.id AND pc.is_active = TRUE AND v.is_active = TRUE "
                    + "AND s.is_active = TRUE AND COALESCE(v.price_override, p.base_price) <= :maxPrice)");
        }
        String where = " WHERE " + String.join(" AND ", predicates);

        String priceFromExpression = "(SELECT MIN(COALESCE(v.price_override, p.base_price)) "
                + "FROM product_colors pc JOIN product_variants v ON v.product_color_id = pc.id "
                + "JOIN sizes s ON s.id = v.size_id "
                + "WHERE pc.product_id = p.id AND pc.is_active = TRUE AND v.is_active = TRUE "
                + "AND s.is_active = TRUE)";
        String orderBy = switch (criteria.sort()) {
            case "price_asc" -> priceFromExpression + " ASC, p.id DESC";
            case "price_desc" -> priceFromExpression + " DESC, p.id DESC";
            case "rating" -> "p.rating_average DESC, p.review_count DESC, p.created_at DESC, p.id DESC";
            case "featured" -> "p.is_featured DESC, p.created_at DESC, p.id DESC";
            default -> "p.created_at DESC, p.id DESC";
        };

        Query dataQuery = entityManager.createNativeQuery(
                "SELECT p.* FROM products p" + where + " ORDER BY " + orderBy, ProductEntity.class);
        Query countQuery = entityManager.createNativeQuery("SELECT COUNT(*) FROM products p" + where);
        bind(dataQuery, criteria);
        bind(countQuery, criteria);
        dataQuery.setFirstResult((criteria.page() - 1) * criteria.pageSize());
        dataQuery.setMaxResults(criteria.pageSize());

        @SuppressWarnings("unchecked")
        List<ProductEntity> content = dataQuery.getResultList();
        long total = ((Number) countQuery.getSingleResult()).longValue();
        return new PageImpl<>(content, PageRequest.of(criteria.page() - 1, criteria.pageSize()), total);
    }

    private static void bind(Query query, Criteria criteria) {
        query.setParameter("allowedCategoryIds", criteria.allowedCategoryIds());
        if (criteria.filterCategoryIds() != null) {
            query.setParameter("filterCategoryIds", criteria.filterCategoryIds());
        }
        if (criteria.q() != null) {
            query.setParameter("q", criteria.q());
        }
        if (criteria.colorSlug() != null) {
            query.setParameter("colorSlug", criteria.colorSlug());
        }
        if (criteria.sizeCode() != null) {
            query.setParameter("sizeCode", criteria.sizeCode());
        }
        if (criteria.minPrice() != null) {
            query.setParameter("minPrice", criteria.minPrice());
        }
        if (criteria.maxPrice() != null) {
            query.setParameter("maxPrice", criteria.maxPrice());
        }
    }

}

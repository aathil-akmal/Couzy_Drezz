package com.couzydrezz.catalog.repository;

import com.couzydrezz.catalog.entity.CategoryEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<CategoryEntity, Long> {

    Optional<CategoryEntity> findBySlug(String slug);

    boolean existsBySlug(String slug);

    boolean existsBySlugAndIdNot(String slug, Long id);

    List<CategoryEntity> findAllByOrderByDisplayOrderAscNameAscIdAsc();

    List<CategoryEntity> findByParentIdOrderByDisplayOrderAscNameAscIdAsc(Long parentId);

    boolean existsByParentId(Long parentId);
}

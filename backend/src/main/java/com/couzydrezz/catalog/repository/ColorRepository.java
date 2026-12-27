package com.couzydrezz.catalog.repository;

import com.couzydrezz.catalog.entity.ColorEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ColorRepository extends JpaRepository<ColorEntity, Long> {

    Optional<ColorEntity> findBySlug(String slug);

    boolean existsBySlug(String slug);

    boolean existsBySlugAndIdNot(String slug, Long id);

    List<ColorEntity> findAllByOrderByNameAscIdAsc();

    List<ColorEntity> findByActiveTrueOrderByNameAscIdAsc();
}

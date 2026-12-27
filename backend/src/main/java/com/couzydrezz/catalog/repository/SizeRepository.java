package com.couzydrezz.catalog.repository;

import com.couzydrezz.catalog.entity.SizeEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SizeRepository extends JpaRepository<SizeEntity, Long> {

    Optional<SizeEntity> findByCode(String code);

    boolean existsByCode(String code);

    boolean existsByCodeAndIdNot(String code, Long id);

    List<SizeEntity> findAllByOrderByDisplayOrderAscLabelAscIdAsc();

    List<SizeEntity> findByActiveTrueOrderByDisplayOrderAscLabelAscIdAsc();
}

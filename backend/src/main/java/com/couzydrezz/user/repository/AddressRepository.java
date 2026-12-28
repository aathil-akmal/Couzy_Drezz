package com.couzydrezz.user.repository;

import com.couzydrezz.user.entity.AddressEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AddressRepository extends JpaRepository<AddressEntity, Long> {

    List<AddressEntity> findByUserIdOrderByIdAsc(Long userId);

    Optional<AddressEntity> findByIdAndUserId(Long id, Long userId);

    long countByUserId(Long userId);
}

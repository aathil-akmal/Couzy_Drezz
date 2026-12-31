package com.couzydrezz.auth.repository;

import com.couzydrezz.auth.entity.SecurityAuditLogEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SecurityAuditLogRepository extends JpaRepository<SecurityAuditLogEntity, Long> {

    List<SecurityAuditLogEntity> findByActionOrderByIdAsc(String action);

    List<SecurityAuditLogEntity> findByTargetTypeAndTargetIdOrderByIdAsc(String targetType, Long targetId);
}

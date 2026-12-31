package com.couzydrezz.notification;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutboxEntity, Long> {

    Optional<NotificationOutboxEntity> findByDedupKey(String dedupKey);

    boolean existsByDedupKey(String dedupKey);
}

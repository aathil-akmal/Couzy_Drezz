package com.couzydrezz.order.repository;

import com.couzydrezz.order.entity.JobRunEntity;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JobRunRepository extends JpaRepository<JobRunEntity, Long> {

    Optional<JobRunEntity> findFirstByJobNameAndStatusAndStartedAtGreaterThanEqualOrderByStartedAtDesc(
            String jobName, String status, Instant threshold);
}

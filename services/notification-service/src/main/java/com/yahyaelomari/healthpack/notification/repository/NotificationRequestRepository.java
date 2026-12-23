package com.yahyaelomari.healthpack.notification.repository;

import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.NotificationStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface NotificationRequestRepository extends JpaRepository<NotificationRequest, UUID> {

    boolean existsByDedupeKey(String dedupeKey);

    /**
     * What is critical goes first. The status is written out and not a parameter, so that PostgreSQL can use the index
     * on waiting rows.
     */
    @Query("select r.id from NotificationRequest r where r.status = PENDING and r.nextAttemptAt <= :now"
            + " order by case when r.priority = CRITICAL then 0 else 1 end, r.nextAttemptAt, r.createdAt")
    List<UUID> findDue(Instant now, Limit limit);

    Page<NotificationRequest> findByStatus(NotificationStatus status, Pageable pageable);
}

package com.yahyaelomari.healthpack.notification.repository;

import com.yahyaelomari.healthpack.notification.domain.Channel;
import com.yahyaelomari.healthpack.notification.domain.DeliveryAttempt;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DeliveryAttemptRepository extends JpaRepository<DeliveryAttempt, UUID> {

    @Query("select a.channel from DeliveryAttempt a where a.requestId = :requestId and a.successful")
    Set<Channel> findSuccessfulChannels(UUID requestId);

    List<DeliveryAttempt> findByRequestIdOrderByAttemptedAt(UUID requestId);
}

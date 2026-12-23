package com.yahyaelomari.healthpack.notification.repository;

import com.yahyaelomari.healthpack.notification.domain.PushSubscription;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, UUID> {

    Optional<PushSubscription> findByEndpoint(String endpoint);

    List<PushSubscription> findByPatientIdOrderByCreatedAtDesc(UUID patientId);

    boolean existsByPatientId(UUID patientId);

    /** Adds a browser, or hands a known one to the patient who uses it now. One statement, so it can't lose a race. */
    @Modifying
    @Query(nativeQuery = true, value = """
                    INSERT INTO push_subscription (id, patient_id, endpoint, p256dh, auth, created_at)
                    VALUES (:id, :patientId, :endpoint, :p256dh, :auth, :now)
                    ON CONFLICT (endpoint) DO UPDATE
                    SET patient_id = excluded.patient_id, p256dh = excluded.p256dh, auth = excluded.auth,
                        created_at = excluded.created_at""")
    void put(UUID id, UUID patientId, String endpoint, String p256dh, String auth, Instant now);
}

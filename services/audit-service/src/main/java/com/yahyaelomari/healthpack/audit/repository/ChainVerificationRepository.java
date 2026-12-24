package com.yahyaelomari.healthpack.audit.repository;

import com.yahyaelomari.healthpack.audit.domain.ChainVerification;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChainVerificationRepository extends JpaRepository<ChainVerification, Long> {

    Optional<ChainVerification> findFirstByOrderByIdDesc();

    /** The last time that everything was right. */
    Optional<ChainVerification> findFirstByBrokenAtIsNullOrderByIdDesc();
}

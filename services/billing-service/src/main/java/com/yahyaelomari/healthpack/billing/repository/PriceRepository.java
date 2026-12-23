package com.yahyaelomari.healthpack.billing.repository;

import com.yahyaelomari.healthpack.billing.domain.Price;
import com.yahyaelomari.healthpack.billing.domain.VisitType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PriceRepository extends JpaRepository<Price, String> {

    Optional<Price> findByVisitType(VisitType visitType);
}

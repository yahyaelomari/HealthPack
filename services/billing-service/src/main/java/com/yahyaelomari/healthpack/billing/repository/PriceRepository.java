package com.yahyaelomari.healthpack.billing.repository;

import com.yahyaelomari.healthpack.billing.domain.Price;
import com.yahyaelomari.healthpack.billing.domain.VisitType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PriceRepository extends JpaRepository<Price, String> {

    Optional<Price> findByVisitType(VisitType visitType);

    @Query("SELECT DISTINCT p.currency FROM Price p WHERE p.currency <> :currency ORDER BY p.currency")
    List<String> findCurrenciesOtherThan(String currency);
}

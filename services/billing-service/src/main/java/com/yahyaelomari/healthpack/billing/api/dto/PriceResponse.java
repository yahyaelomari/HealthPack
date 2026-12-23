package com.yahyaelomari.healthpack.billing.api.dto;

import com.yahyaelomari.healthpack.billing.domain.Money;
import com.yahyaelomari.healthpack.billing.domain.VisitType;
import jakarta.annotation.Nullable;

/** @param visitType a visit of this type is charged with it. Null for everything that is no visit */
public record PriceResponse(
        String code,
        String description,
        Money unitPrice,
        @Nullable VisitType visitType) {}

package com.yahyaelomari.healthpack.billing.mapper;

import com.yahyaelomari.healthpack.billing.api.dto.ClaimResponse;
import com.yahyaelomari.healthpack.billing.domain.Claim;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ClaimMapper {

    ClaimResponse toResponse(Claim claim);
}

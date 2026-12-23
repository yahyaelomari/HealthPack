package com.yahyaelomari.healthpack.identity.mapper;

import com.yahyaelomari.healthpack.identity.api.dto.ConsentResponse;
import com.yahyaelomari.healthpack.identity.domain.Consent;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ConsentMapper {

    ConsentResponse toResponse(Consent consent);
}

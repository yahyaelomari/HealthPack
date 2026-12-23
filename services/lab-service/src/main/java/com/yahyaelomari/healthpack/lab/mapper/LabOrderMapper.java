package com.yahyaelomari.healthpack.lab.mapper;

import com.yahyaelomari.healthpack.lab.api.dto.LabOrderResponse;
import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface LabOrderMapper {

    LabOrderResponse toResponse(LabOrder order);
}

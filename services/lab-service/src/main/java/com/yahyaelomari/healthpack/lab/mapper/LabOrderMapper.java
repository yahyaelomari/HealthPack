package com.yahyaelomari.healthpack.lab.mapper;

import com.yahyaelomari.healthpack.lab.api.dto.LabOrderResponse;
import com.yahyaelomari.healthpack.lab.api.dto.LabResultResponse;
import com.yahyaelomari.healthpack.lab.api.dto.WaitingOrderResponse;
import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import com.yahyaelomari.healthpack.lab.domain.LabResult;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface LabOrderMapper {

    LabOrderResponse toResponse(LabOrder order);

    WaitingOrderResponse toWaiting(LabOrder order);

    LabResultResponse toResponse(LabResult result);
}

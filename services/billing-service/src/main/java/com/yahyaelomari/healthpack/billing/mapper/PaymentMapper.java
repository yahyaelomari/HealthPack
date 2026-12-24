package com.yahyaelomari.healthpack.billing.mapper;

import com.yahyaelomari.healthpack.billing.api.dto.PaymentResponse;
import com.yahyaelomari.healthpack.billing.domain.Payment;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface PaymentMapper {

    PaymentResponse toResponse(Payment payment);
}

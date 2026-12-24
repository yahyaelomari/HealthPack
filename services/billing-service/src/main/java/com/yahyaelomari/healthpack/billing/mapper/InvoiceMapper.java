package com.yahyaelomari.healthpack.billing.mapper;

import com.yahyaelomari.healthpack.billing.api.dto.InvoiceResponse;
import com.yahyaelomari.healthpack.billing.api.dto.InvoiceSummaryResponse;
import com.yahyaelomari.healthpack.billing.api.dto.PriceResponse;
import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.billing.domain.Price;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface InvoiceMapper {

    InvoiceResponse toResponse(Invoice invoice);

    InvoiceSummaryResponse toSummary(Invoice invoice);

    PriceResponse toResponse(Price price);
}

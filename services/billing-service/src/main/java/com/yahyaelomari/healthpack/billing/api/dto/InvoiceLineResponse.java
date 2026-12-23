package com.yahyaelomari.healthpack.billing.api.dto;

import com.yahyaelomari.healthpack.billing.domain.Money;
import java.util.UUID;

public record InvoiceLineResponse(
        UUID id, String code, String description, int quantity, Money unitPrice, Money total) {}

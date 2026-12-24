package com.yahyaelomari.healthpack.billing.service;

import com.yahyaelomari.healthpack.billing.api.dto.PaymentResponse;
import com.yahyaelomari.healthpack.billing.domain.PaymentStatus;
import com.yahyaelomari.healthpack.billing.mapper.PaymentMapper;
import com.yahyaelomari.healthpack.billing.repository.PaymentRepository;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Shows how payments stand. {@link PaymentSaga} makes them. */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PaymentService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "startedAt", "id");

    private final PaymentRepository payments;
    private final PaymentMapper mapper;

    public Page<PaymentResponse> ofInvoice(UUID invoiceId, int page, int size) {
        return payments.findByInvoiceId(invoiceId, PageRequest.of(page, size, NEWEST_FIRST))
                .map(mapper::toResponse);
    }

    /** @param statuses which ones, or nothing for all */
    public Page<PaymentResponse> all(Set<PaymentStatus> statuses, int page, int size) {
        Set<PaymentStatus> wanted = statuses.isEmpty() ? EnumSet.allOf(PaymentStatus.class) : statuses;
        return payments.findByStatusIn(wanted, PageRequest.of(page, size, NEWEST_FIRST))
                .map(mapper::toResponse);
    }
}

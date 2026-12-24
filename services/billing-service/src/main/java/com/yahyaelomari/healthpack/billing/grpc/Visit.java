package com.yahyaelomari.healthpack.billing.grpc;

import com.yahyaelomari.healthpack.billing.domain.VisitType;
import jakarta.annotation.Nullable;
import java.util.UUID;

/**
 * What an invoice needs to know about a visit.
 *
 * @param type null when clinical-service has a new type that this service doesn't know yet
 */
public record Visit(UUID patientId, @Nullable VisitType type) {}

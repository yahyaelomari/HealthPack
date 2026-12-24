package com.yahyaelomari.healthpack.bff.grpc;

import jakarta.annotation.Nullable;
import java.util.UUID;

/** What identity-service knows about a login. Both are null as long as nobody linked it. */
public record LoginRecords(
        @Nullable UUID patientId, @Nullable UUID practitionerId) {}

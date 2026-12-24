package com.yahyaelomari.healthpack.audit.api.dto;

import com.yahyaelomari.healthpack.audit.domain.ChainVerification;
import jakarta.annotation.Nullable;
import java.time.Instant;

/**
 * @param entries how many entries were right, from the first
 * @param brokenAt the first entry that is wrong or missing, or null when nothing is
 */
public record VerificationResponse(
        Instant checkedAt,
        boolean intact,
        long entries,
        String lastHash,
        @Nullable Long brokenAt,
        @Nullable String problem) {

    public static VerificationResponse of(ChainVerification verification) {
        return new VerificationResponse(
                verification.getCheckedAt(),
                verification.isIntact(),
                verification.getEntries(),
                verification.getLastHash(),
                verification.getBrokenAt(),
                verification.getProblem());
    }
}

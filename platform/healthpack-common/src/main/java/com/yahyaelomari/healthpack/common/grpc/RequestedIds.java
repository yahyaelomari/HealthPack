package com.yahyaelomari.healthpack.common.grpc;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.SequencedSet;
import java.util.UUID;

/** Reads the IDs of a batch request, before anything is looked up. */
public final class RequestedIds {

    private RequestedIds() {}

    /**
     * @param most how many IDs one call may have, repeated ones included
     * @return each ID once, in the order they were asked for
     * @throws StatusRuntimeException INVALID_ARGUMENT when there are too many, or one is not a UUID
     */
    public static SequencedSet<UUID> read(List<String> ids, int most) {
        if (ids.size() > most) {
            throw invalid("at most " + most + " ids per call");
        }
        SequencedSet<UUID> read = new LinkedHashSet<>();
        for (String id : ids) {
            try {
                read.add(UUID.fromString(id));
            } catch (IllegalArgumentException e) {
                throw invalid("malformed id");
            }
        }
        return read;
    }

    private static StatusRuntimeException invalid(String problem) {
        return Status.INVALID_ARGUMENT.withDescription(problem).asRuntimeException();
    }
}

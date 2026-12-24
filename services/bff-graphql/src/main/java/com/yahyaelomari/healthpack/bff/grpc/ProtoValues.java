package com.yahyaelomari.healthpack.bff.grpc;

import com.google.protobuf.Timestamp;
import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Between the types of Protobuf and those of Java. */
final class ProtoValues {

    private ProtoValues() {}

    static List<String> texts(Collection<UUID> ids) {
        return ids.stream().map(UUID::toString).toList();
    }

    static Instant instant(Timestamp time) {
        return Instant.ofEpochSecond(time.getSeconds(), time.getNanos());
    }

    /** An optional field that is absent has an empty text in Protobuf, and that would look like an answer. */
    @Nullable
    static String orNull(boolean present, String text) {
        return present ? text : null;
    }
}

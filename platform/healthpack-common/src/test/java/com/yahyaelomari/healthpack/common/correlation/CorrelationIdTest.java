package com.yahyaelomari.healthpack.common.correlation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class CorrelationIdTest {

    @Test
    void aCallersIdIsKept() {
        String id = UUID.randomUUID().toString();

        assertThat(CorrelationId.acceptOrCreate(id)).isEqualTo(id);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "short", "12345678\nERROR a forged log line", "<script>alert(1)</script>"})
    void anythingUnsafeInALogIsReplaced(String received) {
        String id = CorrelationId.acceptOrCreate(received);

        assertThat(id).isNotEqualTo(received);
        assertThat(UUID.fromString(id)).isNotNull();
    }

    @Test
    void aVeryLongIdIsReplaced() {
        assertThat(CorrelationId.acceptOrCreate("a".repeat(65))).hasSize(36);
    }
}

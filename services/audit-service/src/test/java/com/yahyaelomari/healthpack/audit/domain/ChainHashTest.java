package com.yahyaelomari.healthpack.audit.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class ChainHashTest {

    private static final String START = "0".repeat(64);
    private static final Instant TIME = Instant.parse("2099-01-05T09:00:00Z");

    private final ChainHash chain = new ChainHash("a key that is only for this test");

    /** Calculated once with {@code openssl dgst -sha256 -hmac}. If it changes, no older log can be verified. */
    @Test
    void theHashStaysTheSameInEveryVersionOfTheService() {
        assertThat(chain.next(START, 1, TIME, "{}"))
                .isEqualTo("2639a343735c5d11e03ce435b5056002a0d14c47489e946c50044db5ef6515b5");
    }

    @Test
    void everyPartOfAnEntryCounts() {
        String hash = chain.next(START, 1, TIME, "{}");

        assertThat(chain.next("1".repeat(64), 1, TIME, "{}")).isNotEqualTo(hash);
        assertThat(chain.next(START, 2, TIME, "{}")).isNotEqualTo(hash);
        assertThat(chain.next(START, 1, TIME.plusMillis(1), "{}")).isNotEqualTo(hash);
        assertThat(chain.next(START, 1, TIME, "{ }")).isNotEqualTo(hash);
        assertThat(new ChainHash("another key").next(START, 1, TIME, "{}")).isNotEqualTo(hash);
    }
}

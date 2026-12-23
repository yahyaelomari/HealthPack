package com.yahyaelomari.healthpack.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

class UserLinkTest {

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void aLinkNeedsALogin(String subject) {
        UUID target = UUID.randomUUID();

        assertThatThrownBy(() -> new UserLink(subject, LinkType.PATIENT, target))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void twoLinksAreTheSameOnlyWhenTheyAreTheSameRow() {
        UUID id = UUID.randomUUID();

        assertThat(linkWithId(id)).isEqualTo(linkWithId(id)).hasSameHashCodeAs(linkWithId(id));
        assertThat(linkWithId(id)).isNotEqualTo(linkWithId(UUID.randomUUID()));
        assertThat(linkWithId(null)).as("not saved yet").isNotEqualTo(linkWithId(null));
    }

    @Test
    void theLoginStaysOutOfTheLogs() {
        assertThat(linkWithId(UUID.randomUUID())).asString().contains("PATIENT").doesNotContain("login-1");
    }

    private static UserLink linkWithId(UUID id) {
        UserLink link = new UserLink("login-1", LinkType.PATIENT, UUID.randomUUID());
        ReflectionTestUtils.setField(link, "id", id);
        return link;
    }
}

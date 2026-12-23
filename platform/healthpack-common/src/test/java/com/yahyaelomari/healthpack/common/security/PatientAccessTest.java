package com.yahyaelomari.healthpack.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

class PatientAccessTest {

    private static final UUID OWN = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    private final PatientAccess access =
            new PatientAccess(subject -> Optional.ofNullable(Map.of("pat", OWN).get(subject)));

    @AfterEach
    void logOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void aPatientOpensOnlyTheirOwnRecord() {
        logIn("pat", "ROLE_PATIENT");

        assertThatCode(() -> access.check(OWN)).doesNotThrowAnyException();
        assertThatThrownBy(() -> access.check(OTHER)).isInstanceOf(NotYourRecordException.class);
    }

    @Test
    void aPatientWhoseLoginIsNotLinkedOpensNothing() {
        logIn("someone-new", "ROLE_PATIENT");

        assertThat(access.allows(OWN)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ROLE_PRACTITIONER", "ROLE_PHARMACIST", "ROLE_ADMIN"})
    void staffPassWithoutALookup(String role) {
        PatientAccess withoutIdentity = new PatientAccess(subject -> {
            throw new IdentityUnavailableException(null);
        });
        logIn("doc", role);

        assertThat(withoutIdentity.allows(OTHER)).isTrue();
    }

    @Test
    void aLoginWithoutAHealthPackRoleOpensNothing() {
        logIn("pat", "ROLE_offline_access");

        assertThat(access.allows(OWN)).isFalse();
    }

    @Test
    void noLoginOpensNothing() {
        assertThat(access.allows(OWN)).isFalse();

        SecurityContextHolder.getContext()
                .setAuthentication(new AnonymousAuthenticationToken(
                        "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        assertThat(access.allows(OWN)).isFalse();
    }

    @Test
    void aLoginThatIsNotVerifiedOrARecordWithoutAPatientOpensNothing() {
        TestingAuthenticationToken unverified = new TestingAuthenticationToken("doc", null, "ROLE_ADMIN");
        unverified.setAuthenticated(false);
        SecurityContextHolder.getContext().setAuthentication(unverified);
        assertThat(access.allows(OWN)).isFalse();

        logIn("doc", "ROLE_ADMIN");
        assertThat(access.allows(null)).isFalse();
    }

    @Test
    void whenIdentityServiceIsDownThePatientIsNotLetIn() {
        PatientAccess withoutIdentity = new PatientAccess(subject -> {
            throw new IdentityUnavailableException(null);
        });
        logIn("pat", "ROLE_PATIENT");

        assertThatThrownBy(() -> withoutIdentity.allows(OWN)).isInstanceOf(IdentityUnavailableException.class);
    }

    private static void logIn(String subject, String role) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(subject, null, role));
    }
}

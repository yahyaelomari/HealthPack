package com.yahyaelomari.healthpack.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.identity.api.dto.LinkUserRequest;
import com.yahyaelomari.healthpack.identity.api.dto.UserLinkResponse;
import com.yahyaelomari.healthpack.identity.domain.LinkType;
import com.yahyaelomari.healthpack.identity.exception.AlreadyLinkedException;
import com.yahyaelomari.healthpack.identity.exception.PatientNotFoundException;
import com.yahyaelomari.healthpack.identity.exception.UserLinkNotFoundException;
import com.yahyaelomari.healthpack.identity.grpc.PatientClient;
import com.yahyaelomari.healthpack.identity.support.AbstractIntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Against a real Postgres, because the unique constraints are what these rules rest on. */
@SpringBootTest
class UserLinkServiceTest extends AbstractIntegrationTest {

    @Autowired
    private UserLinkService userLinkService;

    @MockitoBean
    private PatientClient patientClient;

    @BeforeEach
    void everyPatientExists() {
        when(patientClient.exists(any())).thenReturn(true);
    }

    @Test
    void aLoginCanBeBothAPatientAndAPractitioner() {
        String subject = newSubject();
        UUID patientId = UUID.randomUUID();
        UUID practitionerId = UUID.randomUUID();
        userLinkService.link(new LinkUserRequest(subject, LinkType.PATIENT, patientId));
        userLinkService.link(new LinkUserRequest(subject, LinkType.PRACTITIONER, practitionerId));

        assertThat(userLinkService.resolve(subject)).isEqualTo(new LinkedIds(patientId, practitionerId));
    }

    @Test
    void anUnknownLoginStandsForNobody() {
        assertThat(userLinkService.resolve(newSubject())).isEqualTo(new LinkedIds(null, null));
    }

    @Test
    void aLoginCannotGetASecondPatient() {
        String subject = newSubject();
        userLinkService.link(new LinkUserRequest(subject, LinkType.PATIENT, UUID.randomUUID()));

        LinkUserRequest second = new LinkUserRequest(subject, LinkType.PATIENT, UUID.randomUUID());
        assertThatThrownBy(() -> userLinkService.link(second)).isInstanceOf(AlreadyLinkedException.class);
    }

    @Test
    void aPatientCannotBelongToTwoLogins() {
        UUID patientId = UUID.randomUUID();
        userLinkService.link(new LinkUserRequest(newSubject(), LinkType.PATIENT, patientId));

        LinkUserRequest second = new LinkUserRequest(newSubject(), LinkType.PATIENT, patientId);
        assertThatThrownBy(() -> userLinkService.link(second)).isInstanceOf(AlreadyLinkedException.class);
    }

    @Test
    void aPatientThatDoesNotExistIsNotLinked() {
        String subject = newSubject();
        UUID patientId = UUID.randomUUID();
        when(patientClient.exists(patientId)).thenReturn(false);

        LinkUserRequest request = new LinkUserRequest(subject, LinkType.PATIENT, patientId);
        assertThatThrownBy(() -> userLinkService.link(request)).isInstanceOf(PatientNotFoundException.class);
        assertThat(userLinkService.resolve(subject).patientId()).isNull();
    }

    @Test
    void aPractitionerIsLinkedWithoutAskingPatientService() {
        userLinkService.link(new LinkUserRequest(newSubject(), LinkType.PRACTITIONER, UUID.randomUUID()));

        verify(patientClient, never()).exists(any());
    }

    @Test
    void theLoginOfARecordIsFoundByItsKindAndId() {
        UUID patientId = UUID.randomUUID();
        UserLinkResponse link =
                userLinkService.link(new LinkUserRequest(newSubject(), LinkType.PATIENT, patientId));

        assertThat(userLinkService.findLinkOf(LinkType.PATIENT, patientId))
                .hasValueSatisfying(found -> assertThat(found.id()).isEqualTo(link.id()));
        assertThat(userLinkService.findLinkOf(LinkType.PRACTITIONER, patientId)).isEmpty();
        assertThat(userLinkService.findLinkOf(LinkType.PATIENT, UUID.randomUUID()))
                .isEmpty();
    }

    @Test
    void afterUnlinkingTheLoginStandsForNobody() {
        String subject = newSubject();
        UUID linkId = userLinkService
                .link(new LinkUserRequest(subject, LinkType.PATIENT, UUID.randomUUID()))
                .id();

        userLinkService.unlink(linkId);

        assertThat(userLinkService.resolve(subject).patientId()).isNull();
        assertThatThrownBy(() -> userLinkService.unlink(linkId)).isInstanceOf(UserLinkNotFoundException.class);
    }

    private static String newSubject() {
        return UUID.randomUUID().toString();
    }
}

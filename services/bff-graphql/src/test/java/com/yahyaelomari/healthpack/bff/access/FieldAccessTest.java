package com.yahyaelomari.healthpack.bff.access;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.bff.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.bff.support.OtherServices;
import com.yahyaelomari.healthpack.proto.patient.BatchGetPatientsRequest;
import com.yahyaelomari.healthpack.proto.patient.BatchGetPatientsResponse;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
import io.grpc.Status;
import java.net.http.HttpRequest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Who sees what, one line for each cell of the table in docs/graphql.md. */
class FieldAccessTest extends AbstractIntegrationTest {

    private static final String NAME = "query($id: ID!) { patient(id: $id) { firstName lastName } }";

    private final UUID id = UUID.randomUUID();

    @ParameterizedTest
    @CsvSource({
        "PRACTITIONER, firstName,                         true",
        "PRACTITIONER, mrn,                               true",
        "PRACTITIONER, birthDate,                         true",
        "PRACTITIONER, closed,                            true",
        "PRACTITIONER, upcomingAppointments { id },       true",
        "PRACTITIONER, timeline { id },                   true",
        "PRACTITIONER, labValues { code },                true",
        "PRACTITIONER, prescriptions { id },              true",
        "ADMIN,        firstName,                         true",
        "ADMIN,        mrn,                               true",
        "ADMIN,        birthDate,                         true",
        "ADMIN,        closed,                            true",
        "ADMIN,        upcomingAppointments { id },       true",
        "ADMIN,        timeline { id },                   false",
        "ADMIN,        labValues { code },                false",
        "ADMIN,        prescriptions { id },              false",
        "PHARMACIST,   firstName,                         true",
        "PHARMACIST,   mrn,                               false",
        "PHARMACIST,   birthDate,                         false",
        "PHARMACIST,   closed,                            true",
        "PHARMACIST,   upcomingAppointments { id },       false",
        "PHARMACIST,   timeline { id },                   false",
        "PHARMACIST,   labValues { code },                false",
        "PHARMACIST,   prescriptions { id },              true",
    })
    void staffSeeWhatTheirWorkNeeds(String role, String field, boolean visible) {
        assertSees(login("somebody", role), id, field, visible);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "firstName",
                "mrn",
                "birthDate",
                "closed",
                "upcomingAppointments { id }",
                "timeline { id }",
                "labValues { code }",
                "prescriptions { id }"
            })
    void patientsSeeAllOfTheirOwnRecord(String field) {
        assertSees(patient(id), id, field, true);
    }

    @Test
    void theDayOfDeathIsForThoseWhoSeeTheBirthDate() {
        OtherServices.answer(
                "BatchGetPatients",
                BatchGetPatientsResponse.newBuilder()
                        .addPatients(GetPatientResponse.newBuilder()
                                .setFound(true)
                                .setId(id.toString())
                                .setLastName("Jones")
                                .setDeceasedDate("2026-03-01"))
                        .build());

        for (String login : List.of(practitioner(), login("office", "ADMIN"), patient(id))) {
            assertSees(login, id, "deceasedOn", true);
        }
        assertSees(login("counter", "PHARMACIST"), id, "deceasedOn", false);
    }

    @Test
    void theReasonOfAnAppointmentIsForThoseWhoTreatThePatientAndForThePatient() {
        String query = "query($id: ID!) { patient(id: $id) { upcomingAppointments { startsAt reason } } }";

        for (String login : List.of(practitioner(), patient(id))) {
            Answer answer = ask(login, query, Map.of("id", id));
            assertThat(answer.errors()).isEmpty();
            assertThat(answer.data("/patient/upcomingAppointments/0/reason").asString())
                    .isEqualTo("a cough");
        }

        Answer admin = ask(login("office", "ADMIN"), query, Map.of("id", id));
        assertThat(admin.errors()).containsExactly("patient.upcomingAppointments[0].reason FORBIDDEN");
        assertThat(admin.data("/patient/upcomingAppointments/0/startsAt").asString())
                .isEqualTo("2099-01-12T09:00:00Z");
        assertThat(admin.json().toString()).doesNotContain("cough");
    }

    /** A patient who guesses an ID can't find out whether somebody has it. */
    @Test
    void somebodyElsesRecordLooksLikeNoRecord() {
        String login = patient(UUID.randomUUID());

        Answer theirs = ask(login, NAME, Map.of("id", id));
        Answer nobodys = ask(login, NAME, Map.of("id", OtherServices.nobody()));

        assertThat(theirs.errors()).containsExactly("patient NOT_FOUND");
        assertThat(theirs.json()).isEqualTo(nobodys.json());
        assertThat(OtherServices.methods()).containsOnly("ResolveSubject");
    }

    @Test
    void inAListAPatientFindsOnlyThemselves() {
        Answer answer = ask(
                patient(id),
                "query($ids: [ID!]!) { patients(ids: $ids) { id timeline { id } } }",
                Map.of("ids", List.of(UUID.randomUUID(), id)));

        assertThat(answer.errors()).containsExactly("patients[0] NOT_FOUND");
        assertThat(answer.data("/patients/1/id").asString()).isEqualTo(id.toString());
        assertThat(OtherServices.calls())
                .filteredOn(call -> call.method().equals("BatchGetPatients"))
                .singleElement()
                .satisfies(call -> assertThat(((BatchGetPatientsRequest) call.request()).getIdsList())
                        .containsExactly(id.toString()));
    }

    @Test
    void aPatientWhoseLoginNobodyLinkedHasNoRecord() {
        Answer answer = ask(login("new", "PATIENT"), NAME, Map.of("id", id));

        assertThat(answer.errors()).containsExactly("patient NOT_FOUND");
    }

    @Test
    void anAdministratorWhoIsAPatientTooSeesTheirOwnRecordAndNoMoreOfOthers() {
        OtherServices.link("both", id, null);
        String both = login("both", "ADMIN", "PATIENT");

        assertSees(both, id, "timeline { id }", true);
        assertSees(both, UUID.randomUUID(), "timeline { id }", false);
        assertSees(both, UUID.randomUUID(), "mrn", true);
    }

    @Test
    void meIsWhoeverIsLoggedIn() {
        OtherServices.link("dana", null, OtherServices.DOCTOR);
        String query = "{ me { patient { id timeline { id } } practitioner { fullName } } }";

        Answer patient = ask(patient(id), query);
        assertThat(patient.errors()).isEmpty();
        assertThat(patient.data("/me/patient/id").asString()).isEqualTo(id.toString());
        assertThat(patient.data("/me/patient/timeline")).hasSize(1);
        assertThat(patient.data("/me/practitioner").isNull()).isTrue();

        assertThat(ask(login("dana", "PRACTITIONER"), query).json())
                .isEqualTo(JSON.readTree(
                        "{\"data\": {\"me\": {\"patient\": null, \"practitioner\": {\"fullName\": \"Dana Doe\"}}}}"));
        assertThat(ask(login("office", "ADMIN"), query).json())
                .isEqualTo(JSON.readTree("{\"data\": {\"me\": {\"patient\": null, \"practitioner\": null}}}"));
    }

    /** The link stays when somebody loses a role, so the link alone must not count. */
    @Test
    void aLinkWithoutItsRoleCountsForNothing() {
        OtherServices.link("former", id, OtherServices.DOCTOR);

        Answer answer = ask(login("former", "PHARMACIST"), "{ me { patient { id } practitioner { id } } }");

        assertThat(answer.json())
                .isEqualTo(JSON.readTree("{\"data\": {\"me\": {\"patient\": null, \"practitioner\": null}}}"));
    }

    @Test
    void withoutIdentityServicePatientsWaitAndPractitionersWorkOn() {
        String patient = patient(id);
        OtherServices.fail("ResolveSubject", Status.UNAVAILABLE);

        assertThat(ask(patient, NAME, Map.of("id", id)).errors()).containsExactly("patient UNAVAILABLE");
        assertThat(ask(practitioner(), NAME, Map.of("id", id)).errors()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"LAB", "SERVICE"})
    void machinesAreRefused(String role) {
        assertThat(ask(login("machine", role), "{ me { patient { id } } }").status())
                .isEqualTo(403);
    }

    /**
     * The gateway has answered 401 before a request without a login gets here. If one does, Spring Security refuses it as
     * a form that another website may have sent, and that is a 403.
     */
    @Test
    void nobodyGetsInWithoutALogin() {
        HttpRequest question = HttpRequest.newBuilder(address("/graphql"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"query\": \"{ __typename }\"}"))
                .build();
        HttpRequest otherPath =
                HttpRequest.newBuilder(address("/actuator/metrics")).build();

        assertThat(send(question).status()).isEqualTo(403);
        assertThat(send(otherPath).status()).isEqualTo(401);
    }

    private void assertSees(String login, UUID patient, String field, boolean visible) {
        String name = field.split(" ")[0];
        int before = OtherServices.calls().size();

        Answer answer =
                ask(login, "query($id: ID!) { patient(id: $id) { lastName " + field + " } }", Map.of("id", patient));

        assertThat(answer.data("/patient/lastName").asString()).isEqualTo("Jones");
        assertThat(answer.data("/patient/" + name).isNull()).isEqualTo(!visible);
        assertThat(answer.errors()).isEqualTo(visible ? List.of() : List.of("patient." + name + " FORBIDDEN"));
        if (!visible) {
            // Refused before anybody was asked for the data
            assertThat(OtherServices.methods()
                            .subList(before, OtherServices.calls().size()))
                    .isSubsetOf("ResolveSubject", "BatchGetPatients");
        }
    }
}

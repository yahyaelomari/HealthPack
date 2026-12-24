package com.yahyaelomari.healthpack.bff.api;

import static com.yahyaelomari.healthpack.bff.support.OtherServices.DOCTOR;
import static com.yahyaelomari.healthpack.bff.support.OtherServices.idOf;
import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.bff.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.bff.support.OtherServices;
import com.yahyaelomari.healthpack.proto.appointment.AppointmentSummary;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetUpcomingAppointmentsResponse;
import com.yahyaelomari.healthpack.proto.appointment.PatientAppointments;
import com.yahyaelomari.healthpack.proto.lab.BatchGetLatestValuesResponse;
import com.yahyaelomari.healthpack.proto.lab.LabValue;
import com.yahyaelomari.healthpack.proto.lab.PatientValues;
import com.yahyaelomari.healthpack.proto.patient.BatchGetPatientsRequest;
import com.yahyaelomari.healthpack.proto.patient.BatchGetPatientsResponse;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
import com.yahyaelomari.healthpack.proto.prescription.BatchGetCurrentPrescriptionsResponse;
import com.yahyaelomari.healthpack.proto.prescription.PatientPrescriptions;
import com.yahyaelomari.healthpack.proto.prescription.PrescriptionSummary;
import com.yahyaelomari.healthpack.proto.timeline.BatchGetTimelinesResponse;
import com.yahyaelomari.healthpack.proto.timeline.PatientTimeline;
import com.yahyaelomari.healthpack.proto.timeline.TimelineEntry;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.EnumSource.Mode;
import org.junit.jupiter.params.provider.ValueSource;

class PatientQueriesTest extends AbstractIntegrationTest {

    private static final String ONE = "query($id: ID!) { patient(id: $id) { ...Everything } } " + EVERYTHING;
    private static final String MANY = "query($ids: [ID!]!) { patients(ids: $ids) { ...Everything } } " + EVERYTHING;
    private static final String WHO = "query($id: ID!) { patient(id: $id) { birthDate deceasedOn closed } }";

    private final UUID id = UUID.randomUUID();

    @Test
    void onePatientWithEverythingAPageShows() {
        String patient = id.toString();

        Answer answer = ask(practitioner(), ONE, Map.of("id", id));

        assertThat(answer.json()).isEqualTo(JSON.readTree("""
                {"data": {"patient": {
                  "id": "%s", "mrn": "P-%s", "firstName": "Pat", "lastName": "Jones",
                  "birthDate": "1990-05-17", "deceasedOn": null, "closed": false,
                  "upcomingAppointments": [{
                    "id": "%s", "startsAt": "2099-01-12T09:00:00Z", "endsAt": "2099-01-12T09:30:00Z",
                    "reason": "a cough",
                    "practitioner": {"id": "%7$s", "fullName": "Dana Doe", "specialty": "CARDIOLOGY"}}],
                  "timeline": [{
                    "id": "%4$s", "kind": "OBSERVATION", "encounterId": "%5$s", "happenedAt": "2099-01-12T09:00:00Z",
                    "visitType": null, "status": null, "code": "29463-7", "text": "Body weight",
                    "value": "70.5", "unit": "kg",
                    "practitioner": {"id": "%7$s", "fullName": "Dana Doe", "specialty": "CARDIOLOGY"}}],
                  "labValues": [{
                    "labOrderId": "%6$s", "code": "2823-3", "display": "Potassium", "value": "6.90", "unit": "mmol/L",
                    "referenceLow": "3.5", "referenceHigh": "5.1", "flag": "CRITICAL_HIGH",
                    "measuredAt": "2099-01-12T09:00:00Z"}],
                  "prescriptions": [{
                    "id": "%8$s", "code": "855332", "display": "warfarin sodium 5 MG Oral Tablet",
                    "dosage": "1 tablet each evening", "refillsLeft": 2,
                    "issuedAt": "2099-01-12T09:00:00Z", "supplyUntil": "2099-01-13T09:00:00Z",
                    "practitioner": {"id": "%7$s", "fullName": "Dana Doe", "specialty": "CARDIOLOGY"}}]
                }}}""".formatted(
                        patient,
                        patient.substring(0, 8),
                        idOf("appointment", patient),
                        idOf("weight", patient),
                        idOf("visit", patient),
                        idOf("order", patient),
                        DOCTOR,
                        idOf("prescription", patient))));
    }

    /** Names of practitioners are a second question to scheduling-service: only its first answer says whose to ask for. */
    @Test
    void fiftyPatientsWithEverythingCostOneCallForEachKindOfThing() {
        List<UUID> ids = Stream.generate(UUID::randomUUID).limit(50).toList();

        Answer answer = ask(practitioner(), MANY, Map.of("ids", ids));

        assertThat(answer.errors()).isEmpty();
        assertThat(IntStream.range(0, 50)
                        .mapToObj(i -> answer.data("/patients/" + i + "/prescriptions/0/practitioner/fullName")
                                .asString()))
                .hasSize(50)
                .containsOnly("Dana Doe");
        assertThat(OtherServices.methods())
                .containsExactlyInAnyOrder(
                        "BatchGetPatients",
                        "BatchGetUpcomingAppointments",
                        "BatchGetTimelines",
                        "BatchGetLatestValues",
                        "BatchGetCurrentPrescriptions",
                        "BatchGetPractitioners");
    }

    @Test
    void onlyWhatTheQueryNamesIsAskedFor() {
        ask(practitioner(), "query($id: ID!) { patient(id: $id) { firstName labValues { value } } }", Map.of("id", id));

        assertThat(OtherServices.methods()).containsExactly("BatchGetPatients", "BatchGetLatestValues");
    }

    @Test
    void theAnswerHasTheOrderOfTheQuestionAndAPlaceForEachOneThatIsMissing() {
        UUID nobody = OtherServices.nobody();
        UUID other = UUID.randomUUID();

        Answer answer = ask(
                practitioner(),
                "query($ids: [ID!]!) { patients(ids: $ids) { id } }",
                Map.of("ids", List.of(other, nobody, id, other)));

        assertThat(answer.data("/patients")).isEqualTo(JSON.readTree("""
                [{"id": "%s"}, null, {"id": "%s"}, {"id": "%1$s"}]""".formatted(other, id)));
        assertThat(answer.errors()).containsExactly("patients[1] NOT_FOUND");
        assertThat(answer.messages()).containsExactly("There is no patient with this ID");
        assertThat(OtherServices.calls())
                .singleElement()
                .satisfies(call -> assertThat(((BatchGetPatientsRequest) call.request()).getIdsList())
                        .containsExactlyInAnyOrder(other.toString(), nobody.toString(), id.toString()));
    }

    @Test
    void anUnknownPatientIsNotFound() {
        Answer answer = ask(practitioner(), ONE, Map.of("id", OtherServices.nobody()));

        assertThat(answer.data("/patient").isNull()).isTrue();
        assertThat(answer.errors()).containsExactly("patient NOT_FOUND");
    }

    @Test
    void nobodyAskedForMeansNothingFound() {
        Answer answer = ask(practitioner(), MANY, Map.of("ids", List.of()));

        assertThat(answer.json()).isEqualTo(JSON.readTree("{\"data\": {\"patients\": []}}"));
        assertThat(OtherServices.calls()).isEmpty();
    }

    @Test
    void moreThanFiftyAreRefused() {
        Answer answer = ask(
                practitioner(),
                "query($ids: [ID!]!) { patients(ids: $ids) { id } }",
                Map.of("ids", Collections.nCopies(51, id)));

        assertThat(answer.errors()).containsExactly("patients BAD_REQUEST");
        assertThat(OtherServices.calls()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{ patient(id: \"42\") { id } }", "{ patient: patients(ids: [42]) { id } }"})
    void anIdThatIsNoneIsRefused(String query) {
        Answer answer = ask(practitioner(), query);

        assertThat(answer.errors()).containsExactly("patient BAD_REQUEST");
        assertThat(answer.messages()).containsExactly("The ID of a patient is a UUID");
        assertThat(OtherServices.calls()).isEmpty();
    }

    @Test
    void aPatientWhoDiedHasTheDayAndAClosedRecord() {
        thePatientIs(GetPatientResponse.newBuilder()
                .setBirthDate("1990-05-17")
                .setDeceasedDate("2026-03-01")
                .setClosed(true));

        Answer answer = ask(practitioner(), WHO, Map.of("id", id));

        assertThat(answer.json())
                .isEqualTo(JSON.readTree("{\"data\": {\"patient\": "
                        + "{\"birthDate\": \"1990-05-17\", \"deceasedOn\": \"2026-03-01\", \"closed\": true}}}"));
        assertThat(OtherServices.methods()).containsExactly("BatchGetPatients");
    }

    /** Without any date, as from a patient-service that is older than these fields. The record still opens. */
    @Test
    void aPatientWhoLeftIsClosedAndHasNoDateOfDeath() {
        thePatientIs(GetPatientResponse.newBuilder().setClosed(true));

        assertThat(ask(practitioner(), WHO, Map.of("id", id)).json())
                .isEqualTo(JSON.readTree(
                        "{\"data\": {\"patient\": {\"birthDate\": null, \"deceasedOn\": null, \"closed\": true}}}"));
    }

    private void thePatientIs(GetPatientResponse.Builder patient) {
        OtherServices.answer(
                "BatchGetPatients",
                BatchGetPatientsResponse.newBuilder()
                        .addPatients(patient.setFound(true).setId(id.toString()))
                        .build());
    }

    @Test
    void whatIsMissingIsNullAndNotEmpty() {
        String patient = id.toString();
        OtherServices.answer(
                "BatchGetUpcomingAppointments",
                BatchGetUpcomingAppointmentsResponse.newBuilder()
                        .addPatients(PatientAppointments.newBuilder()
                                .setPatientId(patient)
                                .addAppointments(AppointmentSummary.newBuilder()
                                        .setId(id.toString())
                                        .setPractitionerId(UUID.randomUUID().toString())))
                        .build());
        OtherServices.answer(
                "BatchGetLatestValues",
                BatchGetLatestValuesResponse.newBuilder()
                        .addPatients(PatientValues.newBuilder()
                                .setPatientId(patient)
                                .addValues(LabValue.newBuilder().setLabOrderId(patient)))
                        .build());
        OtherServices.answer(
                "BatchGetCurrentPrescriptions",
                BatchGetCurrentPrescriptionsResponse.newBuilder()
                        .addPatients(PatientPrescriptions.newBuilder()
                                .setPatientId(patient)
                                .addPrescriptions(PrescriptionSummary.newBuilder()
                                        .setId(patient)
                                        .setPractitionerId(DOCTOR.toString())))
                        .build());

        Answer answer = ask(practitioner(), """
                query($id: ID!) { patient(id: $id) {
                  upcomingAppointments { reason practitioner { id } }
                  labValues { referenceLow referenceHigh flag }
                  prescriptions { supplyUntil }
                } }""", Map.of("id", id));

        assertThat(answer.json()).isEqualTo(JSON.readTree("""
                {"data": {"patient": {
                  "upcomingAppointments": [{"reason": null, "practitioner": null}],
                  "labValues": [{"referenceLow": null, "referenceHigh": null, "flag": null}],
                  "prescriptions": [{"supplyUntil": null}]
                }}}"""));
    }

    @ParameterizedTest
    @EnumSource(mode = Mode.EXCLUDE, names = "UNRECOGNIZED")
    void aKindThatTheSchemaDoesNotHaveIsLeftOut(TimelineEntry.Kind kind) {
        OtherServices.answer(
                "BatchGetTimelines",
                BatchGetTimelinesResponse.newBuilder()
                        .addPatients(PatientTimeline.newBuilder()
                                .setPatientId(id.toString())
                                .addEntries(TimelineEntry.newBuilder()
                                        .setId(id.toString())
                                        .setKind(kind)
                                        .setEncounterId(id.toString())
                                        .setPractitionerId(DOCTOR.toString())))
                        .build());

        Answer answer =
                ask(practitioner(), "query($id: ID!) { patient(id: $id) { timeline { kind } } }", Map.of("id", id));

        assertThat(answer.data("/patient/timeline"))
                .isEqualTo(JSON.readTree(
                        kind == TimelineEntry.Kind.KIND_UNSPECIFIED ? "[]" : "[{\"kind\": \"" + kind + "\"}]"));
    }

    /** An empty list would say that the patient takes nothing. */
    @Test
    void aPatientTheOtherServiceForgotHasNoValueInsteadOfAnEmptyList() {
        OtherServices.answer("BatchGetCurrentPrescriptions", BatchGetCurrentPrescriptionsResponse.getDefaultInstance());

        Answer answer = ask(
                practitioner(), "query($id: ID!) { patient(id: $id) { prescriptions { code } } }", Map.of("id", id));

        assertThat(answer.data("/patient/prescriptions").isNull()).isTrue();
    }
}

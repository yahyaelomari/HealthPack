package com.yahyaelomari.healthpack.patient.grpc;

import com.yahyaelomari.healthpack.patient.domain.ContactInfo;
import com.yahyaelomari.healthpack.patient.domain.Gender;
import com.yahyaelomari.healthpack.patient.domain.Patient;
import com.yahyaelomari.healthpack.patient.repository.PatientRepository;
import com.yahyaelomari.healthpack.proto.patient.BatchGetPatientsRequest;
import com.yahyaelomari.healthpack.proto.patient.BatchGetPatientsResponse;
import com.yahyaelomari.healthpack.proto.patient.GetPatientContactRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientContactResponse;
import com.yahyaelomari.healthpack.proto.patient.GetPatientRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PatientGrpcServiceTest {

    @Mock
    private PatientRepository patientRepository;

    @Mock
    private StreamObserver<GetPatientResponse> responseObserver;

    @Mock
    private StreamObserver<BatchGetPatientsResponse> batchResponseObserver;

    private PatientGrpcService patientGrpcService;

    @BeforeEach
    void setUp() {
        patientGrpcService = new PatientGrpcService(patientRepository, 100);
    }

    @Test
    void returnsFoundWithThePatientWhenItExists() {
        UUID id = UUID.randomUUID();
        Patient patient = Patient.builder().today(LocalDate.now())
                .mrn("P-2026-000001")
                .firstName("John")
                .lastName("Doe")
                .birthDate(LocalDate.of(1990, 1, 1))
                .gender(Gender.MALE)
                .contact(ContactInfo.builder().email("john@example.com").build())
                .build();
        ReflectionTestUtils.setField(patient, "id", id);
        when(patientRepository.findById(id)).thenReturn(Optional.of(patient));

        patientGrpcService.getPatient(
                GetPatientRequest.newBuilder().setId(id.toString()).build(), responseObserver);

        ArgumentCaptor<GetPatientResponse> captor = ArgumentCaptor.forClass(GetPatientResponse.class);
        verify(responseObserver).onNext(captor.capture());
        verify(responseObserver).onCompleted();

        GetPatientResponse response = captor.getValue();
        assertThat(response.getFound()).isTrue();
        assertThat(response.getId()).isEqualTo(id.toString());
        assertThat(response.getMrn()).isEqualTo("P-2026-000001");
        assertThat(response.getFirstName()).isEqualTo("John");
        assertThat(response.getLastName()).isEqualTo("Doe");
    }

    @Test
    void returnsNotFoundWhenThePatientDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(patientRepository.findById(id)).thenReturn(Optional.empty());

        patientGrpcService.getPatient(
                GetPatientRequest.newBuilder().setId(id.toString()).build(), responseObserver);

        ArgumentCaptor<GetPatientResponse> captor = ArgumentCaptor.forClass(GetPatientResponse.class);
        verify(responseObserver).onNext(captor.capture());
        verify(responseObserver).onCompleted();

        assertThat(captor.getValue().getFound()).isFalse();
    }

    // --- getPatientContact tests ---

    @Test
    void theContactOfAPatientHasTheEmailAndThePhone() {
        assertThat(contactOf(patient("john@example.com", "+33 6 12 34 56 78")))
                .isEqualTo(GetPatientContactResponse.newBuilder()
                        .setFound(true)
                        .setEmail("john@example.com")
                        .setPhone("+33 6 12 34 56 78")
                        .build());
    }

    @Test
    void aPatientWithoutAnEmailOrAnyContactIsStillFound() {
        GetPatientContactResponse nothing =
                GetPatientContactResponse.newBuilder().setFound(true).build();

        assertThat(contactOf(patient(null, null))).isEqualTo(nothing);
        // Hibernate leaves the whole object out when all its columns are empty
        Patient withoutContact = patient(null, null);
        ReflectionTestUtils.setField(withoutContact, "contact", null);
        assertThat(contactOf(withoutContact)).isEqualTo(nothing);
    }

    @Test
    void nobodyWritesToAPatientWhoHasDied() {
        Patient patient = patient("john@example.com", null);
        patient.recordDeath(LocalDate.of(2026, 1, 1), LocalDate.now());

        assertThat(contactOf(patient).getDoNotContact()).isTrue();
    }

    @Test
    void anUnknownPatientHasNoContact() {
        assertThat(contactOf(null).getFound()).isFalse();
    }

    private GetPatientContactResponse contactOf(Patient patient) {
        UUID id = UUID.randomUUID();
        when(patientRepository.findById(id)).thenReturn(Optional.ofNullable(patient));
        List<GetPatientContactResponse> answers = new ArrayList<>();
        patientGrpcService.getPatientContact(
                GetPatientContactRequest.newBuilder().setId(id.toString()).build(), new StreamObserver<>() {
                    @Override
                    public void onNext(GetPatientContactResponse response) {
                        answers.add(response);
                    }

                    @Override
                    public void onError(Throwable error) {
                        throw new AssertionError(error);
                    }

                    @Override
                    public void onCompleted() {
                        // one answer is all there is
                    }
                });
        return answers.getFirst();
    }

    @Test
    void aPatientWhoLeftIsFoundButClosed() {
        Patient left = patient(null, null);
        left.deactivate();

        assertThat(lookUp(left).getFound()).isTrue();
        assertThat(lookUp(left).getClosed()).isTrue();
        assertThat(lookUp(patient(null, null)).getClosed()).isFalse();
    }

    @Test
    void aPatientHasABirthDateAndNoDateOfDeathWhileTheyLive() {
        GetPatientResponse living = lookUp(patient(null, null));

        assertThat(living.getBirthDate()).isEqualTo("1990-01-01");
        assertThat(living.getDeceasedDate()).isEmpty();
    }

    @Test
    void aPatientWhoDiedHasTheDayAndIsClosed() {
        Patient dead = patient(null, null);
        dead.recordDeath(LocalDate.of(2026, 3, 1), LocalDate.now());

        GetPatientResponse response = lookUp(dead);

        assertThat(response.getBirthDate()).isEqualTo("1990-01-01");
        assertThat(response.getDeceasedDate()).isEqualTo("2026-03-01");
        assertThat(response.getClosed()).isTrue();
    }

    private GetPatientResponse lookUp(Patient patient) {
        UUID id = UUID.randomUUID();
        ReflectionTestUtils.setField(patient, "id", id);
        when(patientRepository.findById(id)).thenReturn(Optional.of(patient));
        StreamObserver<GetPatientResponse> observer = mock();

        patientGrpcService.getPatient(
                GetPatientRequest.newBuilder().setId(id.toString()).build(), observer);

        ArgumentCaptor<GetPatientResponse> captor = ArgumentCaptor.forClass(GetPatientResponse.class);
        verify(observer).onNext(captor.capture());
        return captor.getValue();
    }

    private static Patient patient(String email, String phone) {
        return Patient.builder().today(LocalDate.now())
                .mrn("P-2026-000002")
                .firstName("John")
                .lastName("Doe")
                .birthDate(LocalDate.of(1990, 1, 1))
                .gender(Gender.MALE)
                .contact(ContactInfo.builder().email(email).phone(phone).build())
                .build();
    }

    // --- batchGetPatients tests ---

    @Test
    void batchGetPatients_emptyRequest_returnsEmptyResponse() {
        ReflectionTestUtils.setField(patientGrpcService, "batchMax", 100);

        patientGrpcService.batchGetPatients(
                BatchGetPatientsRequest.newBuilder().build(), batchResponseObserver);

        ArgumentCaptor<BatchGetPatientsResponse> captor = ArgumentCaptor.forClass(BatchGetPatientsResponse.class);
        verify(batchResponseObserver).onNext(captor.capture());
        verify(batchResponseObserver).onCompleted();
        verify(patientRepository, never()).findAllById(any());

        BatchGetPatientsResponse response = captor.getValue();
        assertThat(response.getPatientsCount()).isEqualTo(0);
        assertThat(response.getMissingIdsCount()).isEqualTo(0);
    }

    @Test
    void batchGetPatients_twoFoundOneMissing_returnsInRequestOrderWithMissing() {
        ReflectionTestUtils.setField(patientGrpcService, "batchMax", 100);

        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        UUID id3 = UUID.randomUUID();

        Patient patient1 = Patient.builder().today(LocalDate.now())
                .mrn("P-2026-000001")
                .firstName("Alice")
                .lastName("Smith")
                .birthDate(LocalDate.of(1990, 1, 1))
                .gender(Gender.FEMALE)
                .contact(ContactInfo.builder().email("alice@example.com").build())
                .build();
        ReflectionTestUtils.setField(patient1, "id", id1);

        Patient patient2 = Patient.builder().today(LocalDate.now())
                .mrn("P-2026-000002")
                .firstName("Bob")
                .lastName("Jones")
                .birthDate(LocalDate.of(1985, 5, 15))
                .gender(Gender.MALE)
                .contact(ContactInfo.builder().email("bob@example.com").build())
                .build();
        ReflectionTestUtils.setField(patient2, "id", id2);

        when(patientRepository.findAllById(org.mockito.ArgumentMatchers.argThat(iterable -> {
                java.util.List<UUID> list = new java.util.ArrayList<>();
                iterable.forEach(list::add);
                return list.size() == 3 && list.contains(id1) && list.contains(id2) && list.contains(id3);
            })))
                .thenReturn(List.of(patient1, patient2));

        patientGrpcService.batchGetPatients(
                BatchGetPatientsRequest.newBuilder()
                        .addIds(id1.toString())
                        .addIds(id2.toString())
                        .addIds(id3.toString())
                        .build(), batchResponseObserver);

        ArgumentCaptor<BatchGetPatientsResponse> captor = ArgumentCaptor.forClass(BatchGetPatientsResponse.class);
        verify(batchResponseObserver).onNext(captor.capture());
        verify(batchResponseObserver).onCompleted();

        BatchGetPatientsResponse response = captor.getValue();
        assertThat(response.getPatientsCount()).isEqualTo(2);
        assertThat(response.getMissingIdsCount()).isEqualTo(1);

        // Patients in request order
        assertThat(response.getPatients(0).getId()).isEqualTo(id1.toString());
        assertThat(response.getPatients(0).getFirstName()).isEqualTo("Alice");
        assertThat(response.getPatients(1).getId()).isEqualTo(id2.toString());
        assertThat(response.getPatients(1).getFirstName()).isEqualTo("Bob");

        // Missing id in request order (canonical UUID.toString())
        assertThat(response.getMissingIds(0)).isEqualTo(id3.toString());
    }

    @Test
    void batchGetPatients_oneLivesAndOneDied_eachHasTheirOwnDates() {
        Patient living = patient(null, null);
        ReflectionTestUtils.setField(living, "id", UUID.randomUUID());
        Patient dead = patient(null, null);
        ReflectionTestUtils.setField(dead, "id", UUID.randomUUID());
        dead.recordDeath(LocalDate.of(2026, 3, 1), LocalDate.now());
        when(patientRepository.findAllById(any())).thenReturn(List.of(living, dead));

        patientGrpcService.batchGetPatients(
                BatchGetPatientsRequest.newBuilder()
                        .addIds(living.getId().toString())
                        .addIds(dead.getId().toString())
                        .build(), batchResponseObserver);

        ArgumentCaptor<BatchGetPatientsResponse> captor = ArgumentCaptor.forClass(BatchGetPatientsResponse.class);
        verify(batchResponseObserver).onNext(captor.capture());
        assertThat(captor.getValue().getPatientsList())
                .extracting(GetPatientResponse::getBirthDate, GetPatientResponse::getDeceasedDate,
                        GetPatientResponse::getClosed)
                .containsExactly(tuple("1990-01-01", "", false), tuple("1990-01-01", "2026-03-01", true));
    }

    @Test
    void batchGetPatients_duplicateIds_returnsEachOnceAndRepositoryGetsDistinct() {
        ReflectionTestUtils.setField(patientGrpcService, "batchMax", 100);

        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();

        Patient patient1 = Patient.builder().today(LocalDate.now())
                .mrn("P-2026-000001")
                .firstName("Alice")
                .lastName("Smith")
                .birthDate(LocalDate.of(1990, 1, 1))
                .gender(Gender.FEMALE)
                .contact(ContactInfo.builder().email("alice@example.com").build())
                .build();
        ReflectionTestUtils.setField(patient1, "id", id1);

        Patient patient2 = Patient.builder().today(LocalDate.now())
                .mrn("P-2026-000002")
                .firstName("Bob")
                .lastName("Jones")
                .birthDate(LocalDate.of(1985, 5, 15))
                .gender(Gender.MALE)
                .contact(ContactInfo.builder().email("bob@example.com").build())
                .build();
        ReflectionTestUtils.setField(patient2, "id", id2);

        when(patientRepository.findAllById(org.mockito.ArgumentMatchers.argThat(iterable -> {
                java.util.List<UUID> list = new java.util.ArrayList<>();
                iterable.forEach(list::add);
                return list.size() == 2 && list.contains(id1) && list.contains(id2);
            })))
                .thenReturn(List.of(patient1, patient2));

        patientGrpcService.batchGetPatients(
                BatchGetPatientsRequest.newBuilder()
                        .addIds(id1.toString())
                        .addIds(id2.toString())
                        .addIds(id1.toString()) // duplicate
                        .addIds(id2.toString()) // duplicate
                        .build(), batchResponseObserver);

        ArgumentCaptor<BatchGetPatientsResponse> captor = ArgumentCaptor.forClass(BatchGetPatientsResponse.class);
        verify(batchResponseObserver).onNext(captor.capture());
        verify(batchResponseObserver).onCompleted();

        // Verify repository called with distinct IDs only
        ArgumentCaptor<Iterable<UUID>> repoCaptor = ArgumentCaptor.forClass(Iterable.class);
        verify(patientRepository).findAllById(repoCaptor.capture());
        List<UUID> calledWith = new ArrayList<>();
        repoCaptor.getValue().forEach(calledWith::add);
        assertThat(calledWith).hasSize(2);
        assertThat(calledWith).containsExactlyInAnyOrder(id1, id2);

        BatchGetPatientsResponse response = captor.getValue();
        assertThat(response.getPatientsCount()).isEqualTo(2);
        assertThat(response.getMissingIdsCount()).isEqualTo(0);

        // Each patient appears once in first-occurrence order
        assertThat(response.getPatients(0).getId()).isEqualTo(id1.toString());
        assertThat(response.getPatients(1).getId()).isEqualTo(id2.toString());
    }

    @Test
    void batchGetPatients_exceedsMax_returnsErrorAndNeverCallsRepository() {
        ReflectionTestUtils.setField(patientGrpcService, "batchMax", 3);

        patientGrpcService.batchGetPatients(
                BatchGetPatientsRequest.newBuilder()
                        .addIds(UUID.randomUUID().toString())
                        .addIds(UUID.randomUUID().toString())
                        .addIds(UUID.randomUUID().toString())
                        .addIds(UUID.randomUUID().toString()) // 4 > 3
                        .build(), batchResponseObserver);

        ArgumentCaptor<Throwable> errorCaptor = ArgumentCaptor.forClass(Throwable.class);
        verify(batchResponseObserver).onError(errorCaptor.capture());
        verify(batchResponseObserver, never()).onNext(any());
        verify(batchResponseObserver, never()).onCompleted();
        verify(patientRepository, never()).findAllById(any());

        Throwable error = errorCaptor.getValue();
        assertThat(error).isInstanceOf(io.grpc.StatusRuntimeException.class);
        io.grpc.StatusRuntimeException sre = (io.grpc.StatusRuntimeException) error;
        assertThat(sre.getStatus().getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT);
        assertThat(sre.getStatus().getDescription()).contains("at most 3 ids per call");
    }

    @Test
    void batchGetPatients_malformedId_returnsErrorAndNeverCallsRepository() {
        ReflectionTestUtils.setField(patientGrpcService, "batchMax", 100);

        patientGrpcService.batchGetPatients(
                BatchGetPatientsRequest.newBuilder()
                        .addIds("not-a-uuid")
                        .build(), batchResponseObserver);

        ArgumentCaptor<Throwable> errorCaptor = ArgumentCaptor.forClass(Throwable.class);
        verify(batchResponseObserver).onError(errorCaptor.capture());
        verify(batchResponseObserver, never()).onNext(any());
        verify(batchResponseObserver, never()).onCompleted();
        verify(patientRepository, never()).findAllById(any());

        Throwable error = errorCaptor.getValue();
        assertThat(error).isInstanceOf(io.grpc.StatusRuntimeException.class);
        io.grpc.StatusRuntimeException sre = (io.grpc.StatusRuntimeException) error;
        assertThat(sre.getStatus().getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT);
        assertThat(sre.getStatus().getDescription()).isEqualTo("malformed id");
        // Description must not contain the bad value
        assertThat(sre.getStatus().getDescription()).doesNotContain("not-a-uuid");
    }

    @Test
    void batchGetPatients_allMissing_returnsEmptyPatientsAllIdsInMissing() {
        ReflectionTestUtils.setField(patientGrpcService, "batchMax", 100);

        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        UUID id3 = UUID.randomUUID();

        when(patientRepository.findAllById(org.mockito.ArgumentMatchers.argThat(iterable -> {
                java.util.List<UUID> list = new java.util.ArrayList<>();
                iterable.forEach(list::add);
                return list.size() == 3 && list.contains(id1) && list.contains(id2) && list.contains(id3);
            })))
                .thenReturn(List.of());

        patientGrpcService.batchGetPatients(
                BatchGetPatientsRequest.newBuilder()
                        .addIds(id1.toString())
                        .addIds(id2.toString())
                        .addIds(id3.toString())
                        .build(), batchResponseObserver);

        ArgumentCaptor<BatchGetPatientsResponse> captor = ArgumentCaptor.forClass(BatchGetPatientsResponse.class);
        verify(batchResponseObserver).onNext(captor.capture());
        verify(batchResponseObserver).onCompleted();

        BatchGetPatientsResponse response = captor.getValue();
        assertThat(response.getPatientsCount()).isEqualTo(0);
        assertThat(response.getMissingIdsCount()).isEqualTo(3);

        // All IDs in missing_ids in request order (canonical UUID.toString())
        assertThat(response.getMissingIds(0)).isEqualTo(id1.toString());
        assertThat(response.getMissingIds(1)).isEqualTo(id2.toString());
        assertThat(response.getMissingIds(2)).isEqualTo(id3.toString());
    }
}
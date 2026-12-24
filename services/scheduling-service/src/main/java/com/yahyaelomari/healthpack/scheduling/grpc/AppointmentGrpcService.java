package com.yahyaelomari.healthpack.scheduling.grpc;

import com.google.protobuf.Timestamp;
import com.yahyaelomari.healthpack.common.grpc.RequestedIds;
import com.yahyaelomari.healthpack.proto.appointment.AppointmentLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.appointment.AppointmentSummary;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetPractitionersRequest;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetPractitionersResponse;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetUpcomingAppointmentsRequest;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetUpcomingAppointmentsResponse;
import com.yahyaelomari.healthpack.proto.appointment.HaveMetRequest;
import com.yahyaelomari.healthpack.proto.appointment.HaveMetResponse;
import com.yahyaelomari.healthpack.proto.appointment.PatientAppointments;
import com.yahyaelomari.healthpack.proto.appointment.PractitionerSummary;
import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import com.yahyaelomari.healthpack.scheduling.domain.AppointmentStatus;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.repository.AppointmentRepository;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.SequencedSet;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.grpc.server.service.GrpcService;

/**
 * Tells other services about appointments, as appointment.proto describes. Only a HealthPack service gets in:
 * ServiceTokenServerAutoConfiguration in healthpack-common refuses every call without a service token.
 */
@GrpcService
@RequiredArgsConstructor
public class AppointmentGrpcService extends AppointmentLookupServiceGrpc.AppointmentLookupServiceImplBase {

    private static final int MOST_IDS = 100;
    private static final int MOST_APPOINTMENTS = 20;
    private static final int USUAL_APPOINTMENTS = 5;

    private final AppointmentRepository appointments;
    private final PractitionerRepository practitioners;
    private final Clock clinicClock;

    @Override
    public void haveMet(HaveMetRequest request, StreamObserver<HaveMetResponse> answer) {
        answer(answer, () -> {
            UUID patient = idOf(request.getPatientId());
            UUID practitioner = idOf(request.getPractitionerId());
            return HaveMetResponse.newBuilder()
                    .setMet(appointments.existsByPatientIdAndPractitionerIdAndStatusNot(
                            patient, practitioner, AppointmentStatus.CANCELLED))
                    .build();
        });
    }

    @Override
    public void batchGetUpcomingAppointments(
            BatchGetUpcomingAppointmentsRequest request, StreamObserver<BatchGetUpcomingAppointmentsResponse> answer) {
        answer(answer, () -> {
            SequencedSet<UUID> patients = RequestedIds.read(request.getPatientIdsList(), MOST_IDS);
            Map<UUID, List<Appointment>> found =
                    appointments
                            .findUpcoming(patients.toArray(UUID[]::new), clinicClock.instant(), limitOf(request))
                            .stream()
                            .collect(Collectors.groupingBy(Appointment::getPatientId));

            BatchGetUpcomingAppointmentsResponse.Builder response = BatchGetUpcomingAppointmentsResponse.newBuilder();
            for (UUID patient : patients) {
                response.addPatients(PatientAppointments.newBuilder()
                        .setPatientId(patient.toString())
                        .addAllAppointments(found.getOrDefault(patient, List.of()).stream()
                                .map(AppointmentGrpcService::summaryOf)
                                .toList()));
            }
            return response.build();
        });
    }

    @Override
    public void batchGetPractitioners(
            BatchGetPractitionersRequest request, StreamObserver<BatchGetPractitionersResponse> answer) {
        answer(
                answer,
                () -> BatchGetPractitionersResponse.newBuilder()
                        .addAllPractitioners(
                                practitioners.findAllById(RequestedIds.read(request.getIdsList(), MOST_IDS)).stream()
                                        .map(AppointmentGrpcService::summaryOf)
                                        .toList())
                        .build());
    }

    private static <T> void answer(StreamObserver<T> answer, Supplier<T> work) {
        T response;
        try {
            response = work.get();
        } catch (StatusRuntimeException refused) {
            answer.onError(refused);
            return;
        }
        answer.onNext(response);
        answer.onCompleted();
    }

    private static UUID idOf(String id) {
        return RequestedIds.read(List.of(id), 1).getFirst();
    }

    private static int limitOf(BatchGetUpcomingAppointmentsRequest request) {
        int limit = request.getLimit();
        if (limit < 0 || limit > MOST_APPOINTMENTS) {
            throw Status.INVALID_ARGUMENT
                    .withDescription("limit is 1 to " + MOST_APPOINTMENTS)
                    .asRuntimeException();
        }
        return limit == 0 ? USUAL_APPOINTMENTS : limit;
    }

    private static AppointmentSummary summaryOf(Appointment appointment) {
        AppointmentSummary.Builder summary = AppointmentSummary.newBuilder()
                .setId(appointment.getId().toString())
                .setPractitionerId(appointment.getPractitionerId().toString())
                .setStartsAt(timestamp(appointment.getSlotStart()))
                .setEndsAt(timestamp(appointment.getSlotEnd()));
        if (appointment.getReason() != null) {
            summary.setReason(appointment.getReason());
        }
        return summary.build();
    }

    private static PractitionerSummary summaryOf(Practitioner practitioner) {
        return PractitionerSummary.newBuilder()
                .setId(practitioner.getId().toString())
                .setFullName(practitioner.getFullName())
                .setSpecialty(practitioner.getSpecialty().name())
                .build();
    }

    private static Timestamp timestamp(Instant time) {
        return Timestamp.newBuilder()
                .setSeconds(time.getEpochSecond())
                .setNanos(time.getNano())
                .build();
    }
}

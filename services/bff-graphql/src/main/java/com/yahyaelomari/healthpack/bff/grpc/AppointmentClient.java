package com.yahyaelomari.healthpack.bff.grpc;

import com.yahyaelomari.healthpack.bff.api.dto.Appointment;
import com.yahyaelomari.healthpack.bff.api.dto.Practitioner;
import com.yahyaelomari.healthpack.bff.exception.ServiceUnavailableException;
import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.appointment.AppointmentLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.appointment.AppointmentLookupServiceGrpc.AppointmentLookupServiceBlockingStub;
import com.yahyaelomari.healthpack.proto.appointment.AppointmentSummary;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetPractitionersRequest;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetPractitionersResponse;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetUpcomingAppointmentsRequest;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetUpcomingAppointmentsResponse;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

/** Asks scheduling-service for appointments, and for the people they are with. */
@Component
public class AppointmentClient {

    private final AppointmentLookupServiceBlockingStub stub;
    private final Duration deadline;

    public AppointmentClient(
            GrpcChannelFactory channels, @Value("${healthpack.grpc.scheduling.deadline}") Duration deadline) {
        this.stub = AppointmentLookupServiceGrpc.newBlockingStub(channels.createChannel("scheduling"));
        this.deadline = deadline;
    }

    /** @return the next ones of each patient, the soonest first */
    public Map<UUID, List<Appointment>> upcoming(Collection<UUID> patientIds) {
        BatchGetUpcomingAppointmentsRequest request = BatchGetUpcomingAppointmentsRequest.newBuilder()
                .addAllPatientIds(ProtoValues.texts(patientIds))
                .build();
        return ask(timed -> timed.batchGetUpcomingAppointments(request))
                .map(BatchGetUpcomingAppointmentsResponse::getPatientsList)
                .orElse(List.of())
                .stream()
                .collect(Collectors.toMap(
                        patient -> UUID.fromString(patient.getPatientId()),
                        patient -> patient.getAppointmentsList().stream()
                                .map(AppointmentClient::read)
                                .toList()));
    }

    /** @return those that exist, by ID */
    public Map<UUID, Practitioner> practitioners(Collection<UUID> ids) {
        BatchGetPractitionersRequest request = BatchGetPractitionersRequest.newBuilder()
                .addAllIds(ProtoValues.texts(ids))
                .build();
        return ask(timed -> timed.batchGetPractitioners(request))
                .map(BatchGetPractitionersResponse::getPractitionersList)
                .orElse(List.of())
                .stream()
                .map(found ->
                        new Practitioner(UUID.fromString(found.getId()), found.getFullName(), found.getSpecialty()))
                .collect(Collectors.toMap(Practitioner::id, Function.identity()));
    }

    private <R> Optional<R> ask(Function<AppointmentLookupServiceBlockingStub, R> call) {
        return GrpcCalls.find(stub, deadline, call, cause -> new ServiceUnavailableException("scheduling", cause));
    }

    private static Appointment read(AppointmentSummary appointment) {
        return new Appointment(
                UUID.fromString(appointment.getId()),
                UUID.fromString(appointment.getPractitionerId()),
                ProtoValues.instant(appointment.getStartsAt()),
                ProtoValues.instant(appointment.getEndsAt()),
                ProtoValues.orNull(appointment.hasReason(), appointment.getReason()),
                false);
    }
}

package com.yahyaelomari.healthpack.chat.support;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.proto.ai.AiAssistantServiceGrpc;
import com.yahyaelomari.healthpack.proto.ai.AskEvent;
import com.yahyaelomari.healthpack.proto.ai.AskRequest;
import com.yahyaelomari.healthpack.proto.appointment.AppointmentLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.appointment.HaveMetRequest;
import com.yahyaelomari.healthpack.proto.appointment.HaveMetResponse;
import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectRequest;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectResponse;
import com.yahyaelomari.healthpack.proto.patient.GetPatientRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
import io.grpc.Grpc;
import io.grpc.InsecureServerCredentials;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Stands in for identity, patient, scheduling and ai-service, over real gRPC on a real port. Each test invents its own
 * people, so nothing has to be cleaned up but what is down.
 */
public final class OtherServices {

    private static final Map<String, Caller> LOGINS = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> PATIENTS = new ConcurrentHashMap<>();
    private static final Set<String> MET = ConcurrentHashMap.newKeySet();
    private static final Set<String> DOWN = ConcurrentHashMap.newKeySet();

    private static volatile BiConsumer<AskRequest, StreamObserver<AskEvent>> assistant;

    private static final Server SERVER = start();

    private OtherServices() {}

    static String target() {
        return "static://localhost:" + SERVER.getPort();
    }

    /** A login that is linked to a patient. */
    public static Caller patient() {
        Caller caller = link(UUID.randomUUID(), null);
        PATIENTS.put(caller.patientId().toString(), true);
        return caller;
    }

    /** A login that is linked to a practitioner. */
    public static Caller practitioner() {
        return link(null, UUID.randomUUID());
    }

    /** A login with these records, each of which may be null. */
    public static Caller link(UUID patientId, UUID practitionerId) {
        return link(UUID.randomUUID().toString(), patientId, practitionerId);
    }

    public static Caller link(String login, UUID patientId, UUID practitionerId) {
        Caller caller = new Caller(login, patientId, practitionerId);
        LOGINS.put(caller.login(), caller);
        return caller;
    }

    public static void unlink(Caller caller) {
        LOGINS.remove(caller.login());
    }

    /** They have an appointment. */
    public static void meet(Caller patient, Caller practitioner) {
        MET.add(patient.patientId() + " " + practitioner.practitionerId());
    }

    public static void left(Caller patient) {
        PATIENTS.put(patient.patientId().toString(), false);
    }

    /** @param service identity, patient or scheduling */
    public static void stop(String service) {
        DOWN.add(service);
    }

    public static void startAll() {
        DOWN.clear();
    }

    /** What the assistant does with the next questions. */
    public static void assistantAnswers(BiConsumer<AskRequest, StreamObserver<AskEvent>> behaviour) {
        assistant = behaviour;
    }

    private static Server start() {
        try {
            return Grpc.newServerBuilderForPort(0, InsecureServerCredentials.create())
                    .addService(new Identity())
                    .addService(new Patients())
                    .addService(new Appointments())
                    .addService(new Assistant())
                    .build()
                    .start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static <T> void answer(String service, StreamObserver<T> observer, T answer) {
        if (DOWN.contains(service)) {
            observer.onError(Status.UNAVAILABLE.asRuntimeException());
            return;
        }
        observer.onNext(answer);
        observer.onCompleted();
    }

    private static final class Identity extends IdentityServiceGrpc.IdentityServiceImplBase {

        @Override
        public void resolveSubject(ResolveSubjectRequest request, StreamObserver<ResolveSubjectResponse> observer) {
            Caller caller = LOGINS.get(request.getSubject());
            ResolveSubjectResponse.Builder records = ResolveSubjectResponse.newBuilder();
            if (caller != null && caller.patientId() != null) {
                records.setPatientId(caller.patientId().toString());
            }
            if (caller != null && caller.practitionerId() != null) {
                records.setPractitionerId(caller.practitionerId().toString());
            }
            answer("identity", observer, records.build());
        }
    }

    private static final class Patients extends PatientLookupServiceGrpc.PatientLookupServiceImplBase {

        @Override
        public void getPatient(GetPatientRequest request, StreamObserver<GetPatientResponse> observer) {
            Boolean active = PATIENTS.get(request.getId());
            answer(
                    "patient",
                    observer,
                    GetPatientResponse.newBuilder()
                            .setFound(active != null)
                            .setClosed(Boolean.FALSE.equals(active))
                            .build());
        }
    }

    private static final class Appointments extends AppointmentLookupServiceGrpc.AppointmentLookupServiceImplBase {

        @Override
        public void haveMet(HaveMetRequest request, StreamObserver<HaveMetResponse> observer) {
            answer(
                    "scheduling",
                    observer,
                    HaveMetResponse.newBuilder()
                            .setMet(MET.contains(request.getPatientId() + " " + request.getPractitionerId()))
                            .build());
        }
    }

    private static final class Assistant extends AiAssistantServiceGrpc.AiAssistantServiceImplBase {

        @Override
        public void ask(AskRequest request, StreamObserver<AskEvent> observer) {
            assistant.accept(request, observer);
        }
    }
}

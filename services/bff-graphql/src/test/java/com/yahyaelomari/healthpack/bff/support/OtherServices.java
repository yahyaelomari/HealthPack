package com.yahyaelomari.healthpack.bff.support;

import com.google.protobuf.Message;
import com.google.protobuf.Timestamp;
import com.yahyaelomari.healthpack.proto.appointment.AppointmentLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.appointment.AppointmentSummary;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetPractitionersRequest;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetPractitionersResponse;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetUpcomingAppointmentsRequest;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetUpcomingAppointmentsResponse;
import com.yahyaelomari.healthpack.proto.appointment.PatientAppointments;
import com.yahyaelomari.healthpack.proto.appointment.PractitionerSummary;
import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectRequest;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectResponse;
import com.yahyaelomari.healthpack.proto.lab.BatchGetLatestValuesRequest;
import com.yahyaelomari.healthpack.proto.lab.BatchGetLatestValuesResponse;
import com.yahyaelomari.healthpack.proto.lab.LabReportLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.lab.LabValue;
import com.yahyaelomari.healthpack.proto.lab.PatientValues;
import com.yahyaelomari.healthpack.proto.patient.BatchGetPatientsRequest;
import com.yahyaelomari.healthpack.proto.patient.BatchGetPatientsResponse;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.prescription.BatchGetCurrentPrescriptionsRequest;
import com.yahyaelomari.healthpack.proto.prescription.BatchGetCurrentPrescriptionsResponse;
import com.yahyaelomari.healthpack.proto.prescription.PatientPrescriptions;
import com.yahyaelomari.healthpack.proto.prescription.PrescriptionLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.prescription.PrescriptionSummary;
import com.yahyaelomari.healthpack.proto.terminology.ConceptInfo;
import com.yahyaelomari.healthpack.proto.terminology.SearchConceptsRequest;
import com.yahyaelomari.healthpack.proto.terminology.SearchConceptsResponse;
import com.yahyaelomari.healthpack.proto.terminology.TerminologyServiceGrpc;
import com.yahyaelomari.healthpack.proto.timeline.BatchGetTimelinesRequest;
import com.yahyaelomari.healthpack.proto.timeline.BatchGetTimelinesResponse;
import com.yahyaelomari.healthpack.proto.timeline.PatientTimeline;
import com.yahyaelomari.healthpack.proto.timeline.TimelineEntry;
import com.yahyaelomari.healthpack.proto.timeline.TimelineLookupServiceGrpc;
import io.grpc.Context;
import io.grpc.Contexts;
import io.grpc.Grpc;
import io.grpc.InsecureServerCredentials;
import io.grpc.Metadata;
import io.grpc.Server;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Stands in for the seven services behind the BFF, over real gRPC on a real port. Everybody has the same invented data:
 * one appointment, one timeline entry, one lab value and one prescription, all with {@link #DOCTOR}. It writes down each
 * call, so a test can count them.
 */
public final class OtherServices {

    public static final UUID DOCTOR = UUID.fromString("00000000-0000-0000-0000-00000000d0c0");
    public static final Instant NINE = Instant.parse("2099-01-12T09:00:00Z");

    /** One call: such as "BatchGetPatients", what was asked, and the headers that came with it. */
    public record Call(String method, Message request, String correlationId, String trace) {}

    /** What a service does instead of its work. */
    @FunctionalInterface
    public interface Trouble {
        void before() throws Exception;
    }

    private static final Metadata.Key<String> CORRELATION_ID =
            Metadata.Key.of("x-correlation-id", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> TRACE = Metadata.Key.of("traceparent", Metadata.ASCII_STRING_MARSHALLER);
    private static final Context.Key<Metadata> HEADERS = Context.key("headers");

    private static final Map<String, ResolveSubjectResponse> LOGINS = new ConcurrentHashMap<>();
    private static final Set<String> NO_SUCH_PATIENT = ConcurrentHashMap.newKeySet();
    private static final Map<String, Message> ANSWERS = new ConcurrentHashMap<>();
    private static final Map<String, Trouble> TROUBLES = new ConcurrentHashMap<>();
    private static final List<Call> CALLS = new CopyOnWriteArrayList<>();

    private static final Server SERVER = start();

    private OtherServices() {}

    static String target() {
        return "static://localhost:" + SERVER.getPort();
    }

    public static void reset() {
        LOGINS.clear();
        NO_SUCH_PATIENT.clear();
        ANSWERS.clear();
        TROUBLES.clear();
        CALLS.clear();
    }

    /** @param patientId or practitionerId may be null */
    public static void link(String subject, UUID patientId, UUID practitionerId) {
        ResolveSubjectResponse.Builder records = ResolveSubjectResponse.newBuilder();
        if (patientId != null) {
            records.setPatientId(patientId.toString());
        }
        if (practitionerId != null) {
            records.setPractitionerId(practitionerId.toString());
        }
        LOGINS.put(subject, records.build());
    }

    public static UUID nobody() {
        UUID id = UUID.randomUUID();
        NO_SUCH_PATIENT.add(id.toString());
        return id;
    }

    /** The next calls of this method get this answer. */
    public static void answer(String method, Message answer) {
        ANSWERS.put(method, answer);
    }

    /** The next calls of this method end like this. */
    public static void fail(String method, Status status) {
        trouble(method, () -> {
            throw status.asRuntimeException();
        });
    }

    public static void trouble(String method, Trouble trouble) {
        TROUBLES.put(method, trouble);
    }

    public static List<Call> calls() {
        return List.copyOf(CALLS);
    }

    public static List<String> methods() {
        return CALLS.stream().map(Call::method).toList();
    }

    public static Timestamp at(Instant time) {
        return Timestamp.newBuilder().setSeconds(time.getEpochSecond()).build();
    }

    /** The same one again for the same patient and purpose. */
    public static UUID idOf(String purpose, String patientId) {
        return UUID.nameUUIDFromBytes((purpose + patientId).getBytes(StandardCharsets.UTF_8));
    }

    private static Server start() {
        try {
            return Grpc.newServerBuilderForPort(0, InsecureServerCredentials.create())
                    .intercept(new Headers())
                    .addService(new Identity())
                    .addService(new Patients())
                    .addService(new Appointments())
                    .addService(new Timelines())
                    .addService(new LabValues())
                    .addService(new Prescriptions())
                    .addService(new Terminology())
                    .build()
                    .start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends Message> void reply(
            String method, Message request, StreamObserver<T> observer, T usualAnswer) {
        Metadata headers = HEADERS.get();
        CALLS.add(new Call(method, request, headers.get(CORRELATION_ID), headers.get(TRACE)));
        try {
            TROUBLES.getOrDefault(method, () -> {}).before();
        } catch (Exception e) {
            observer.onError(e);
            return;
        }
        observer.onNext((T) ANSWERS.getOrDefault(method, usualAnswer));
        observer.onCompleted();
    }

    private static final class Headers implements ServerInterceptor {
        @Override
        public <Q, A> ServerCall.Listener<Q> interceptCall(
                ServerCall<Q, A> call, Metadata headers, ServerCallHandler<Q, A> next) {
            return Contexts.interceptCall(Context.current().withValue(HEADERS, headers), call, headers, next);
        }
    }

    private static final class Identity extends IdentityServiceGrpc.IdentityServiceImplBase {
        @Override
        public void resolveSubject(ResolveSubjectRequest request, StreamObserver<ResolveSubjectResponse> observer) {
            reply(
                    "ResolveSubject",
                    request,
                    observer,
                    LOGINS.getOrDefault(request.getSubject(), ResolveSubjectResponse.getDefaultInstance()));
        }
    }

    private static final class Patients extends PatientLookupServiceGrpc.PatientLookupServiceImplBase {
        @Override
        public void batchGetPatients(
                BatchGetPatientsRequest request, StreamObserver<BatchGetPatientsResponse> observer) {
            BatchGetPatientsResponse.Builder found = BatchGetPatientsResponse.newBuilder();
            for (String id : request.getIdsList()) {
                if (NO_SUCH_PATIENT.contains(id)) {
                    found.addMissingIds(id);
                } else {
                    found.addPatients(GetPatientResponse.newBuilder()
                            .setFound(true)
                            .setId(id)
                            .setMrn("P-" + id.substring(0, 8))
                            .setFirstName("Pat")
                            .setLastName("Jones")
                            .setBirthDate("1990-05-17"));
                }
            }
            reply("BatchGetPatients", request, observer, found.build());
        }
    }

    private static final class Appointments extends AppointmentLookupServiceGrpc.AppointmentLookupServiceImplBase {
        @Override
        public void batchGetUpcomingAppointments(
                BatchGetUpcomingAppointmentsRequest request,
                StreamObserver<BatchGetUpcomingAppointmentsResponse> observer) {
            BatchGetUpcomingAppointmentsResponse.Builder found = BatchGetUpcomingAppointmentsResponse.newBuilder();
            for (String id : request.getPatientIdsList()) {
                found.addPatients(PatientAppointments.newBuilder()
                        .setPatientId(id)
                        .addAppointments(AppointmentSummary.newBuilder()
                                .setId(idOf("appointment", id).toString())
                                .setPractitionerId(DOCTOR.toString())
                                .setStartsAt(at(NINE))
                                .setEndsAt(at(NINE.plusSeconds(1800)))
                                .setReason("a cough")));
            }
            reply("BatchGetUpcomingAppointments", request, observer, found.build());
        }

        @Override
        public void batchGetPractitioners(
                BatchGetPractitionersRequest request, StreamObserver<BatchGetPractitionersResponse> observer) {
            BatchGetPractitionersResponse.Builder found = BatchGetPractitionersResponse.newBuilder();
            for (String id : request.getIdsList()) {
                if (id.equals(DOCTOR.toString())) {
                    found.addPractitioners(PractitionerSummary.newBuilder()
                            .setId(id)
                            .setFullName("Dana Doe")
                            .setSpecialty("CARDIOLOGY"));
                }
            }
            reply("BatchGetPractitioners", request, observer, found.build());
        }
    }

    private static final class Timelines extends TimelineLookupServiceGrpc.TimelineLookupServiceImplBase {
        @Override
        public void batchGetTimelines(
                BatchGetTimelinesRequest request, StreamObserver<BatchGetTimelinesResponse> observer) {
            BatchGetTimelinesResponse.Builder found = BatchGetTimelinesResponse.newBuilder();
            for (String id : request.getPatientIdsList()) {
                found.addPatients(PatientTimeline.newBuilder()
                        .setPatientId(id)
                        .addEntries(TimelineEntry.newBuilder()
                                .setId(idOf("weight", id).toString())
                                .setKind(TimelineEntry.Kind.OBSERVATION)
                                .setEncounterId(idOf("visit", id).toString())
                                .setPractitionerId(DOCTOR.toString())
                                .setHappenedAt(at(NINE))
                                .setCode("29463-7")
                                .setText("Body weight")
                                .setValue("70.5")
                                .setUnit("kg")));
            }
            reply("BatchGetTimelines", request, observer, found.build());
        }
    }

    private static final class LabValues extends LabReportLookupServiceGrpc.LabReportLookupServiceImplBase {
        @Override
        public void batchGetLatestValues(
                BatchGetLatestValuesRequest request, StreamObserver<BatchGetLatestValuesResponse> observer) {
            BatchGetLatestValuesResponse.Builder found = BatchGetLatestValuesResponse.newBuilder();
            for (String id : request.getPatientIdsList()) {
                found.addPatients(PatientValues.newBuilder()
                        .setPatientId(id)
                        .addValues(LabValue.newBuilder()
                                .setLabOrderId(idOf("order", id).toString())
                                .setCode("2823-3")
                                .setDisplay("Potassium")
                                .setValue("6.90")
                                .setUnit("mmol/L")
                                .setReferenceLow("3.5")
                                .setReferenceHigh("5.1")
                                .setFlag("CRITICAL_HIGH")
                                .setMeasuredAt(at(NINE))));
            }
            reply("BatchGetLatestValues", request, observer, found.build());
        }
    }

    private static final class Prescriptions extends PrescriptionLookupServiceGrpc.PrescriptionLookupServiceImplBase {
        @Override
        public void batchGetCurrentPrescriptions(
                BatchGetCurrentPrescriptionsRequest request,
                StreamObserver<BatchGetCurrentPrescriptionsResponse> observer) {
            BatchGetCurrentPrescriptionsResponse.Builder found = BatchGetCurrentPrescriptionsResponse.newBuilder();
            for (String id : request.getPatientIdsList()) {
                found.addPatients(PatientPrescriptions.newBuilder()
                        .setPatientId(id)
                        .addPrescriptions(PrescriptionSummary.newBuilder()
                                .setId(idOf("prescription", id).toString())
                                .setPractitionerId(DOCTOR.toString())
                                .setCode("855332")
                                .setDisplay("warfarin sodium 5 MG Oral Tablet")
                                .setDosage("1 tablet each evening")
                                .setRefillsLeft(2)
                                .setIssuedAt(at(NINE))
                                .setSupplyUntil(at(NINE.plusSeconds(86_400)))));
            }
            reply("BatchGetCurrentPrescriptions", request, observer, found.build());
        }
    }

    private static final class Terminology extends TerminologyServiceGrpc.TerminologyServiceImplBase {
        @Override
        public void searchConcepts(SearchConceptsRequest request, StreamObserver<SearchConceptsResponse> observer) {
            reply(
                    "SearchConcepts",
                    request,
                    observer,
                    SearchConceptsResponse.newBuilder()
                            .addConcepts(ConceptInfo.newBuilder()
                                    .setCode("29463-7")
                                    .setDisplay("Body weight")
                                    .setCategory(request.getCategory())
                                    .setActive(true)
                                    .setUnit("kg"))
                            .addConcepts(ConceptInfo.newBuilder()
                                    .setCode("8302-2")
                                    .setDisplay("Body height")
                                    .setCategory(request.getCategory())
                                    .setActive(true))
                            .build());
        }
    }
}

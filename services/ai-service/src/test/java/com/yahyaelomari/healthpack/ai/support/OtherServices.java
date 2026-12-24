package com.yahyaelomari.healthpack.ai.support;

import com.yahyaelomari.healthpack.proto.document.DocumentTextServiceGrpc;
import com.yahyaelomari.healthpack.proto.document.GetDocumentTextRequest;
import com.yahyaelomari.healthpack.proto.document.GetDocumentTextResponse;
import com.yahyaelomari.healthpack.proto.document.ListDocumentsRequest;
import com.yahyaelomari.healthpack.proto.document.ListDocumentsResponse;
import com.yahyaelomari.healthpack.proto.identity.CheckConsentRequest;
import com.yahyaelomari.healthpack.proto.identity.CheckConsentResponse;
import com.yahyaelomari.healthpack.proto.identity.ConsentScope;
import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectRequest;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectResponse;
import com.yahyaelomari.healthpack.proto.patient.GetPatientContactRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientContactResponse;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Stands in for identity, patient and document-service, over real gRPC on a real port. Each test invents its own
 * people, so nothing has to be cleaned up but what is down.
 */
public final class OtherServices {

    public static final String FIRST_NAME = "Zoé";
    public static final String LAST_NAME = "Van Der Berg";
    public static final String PATIENT_NUMBER = "P-2026-000123";
    public static final String EMAIL = "zoe.vdb@example.com";
    public static final String PHONE = "+32 470 12 34 56";

    /** A step of the list. The real one is 100, but then a test would need more documents. */
    private static final int STEP = 2;

    private static final Set<String> PATIENTS = ConcurrentHashMap.newKeySet();
    private static final Set<String> ALLOWED = ConcurrentHashMap.newKeySet();
    private static final Map<String, String> LOGINS = new ConcurrentHashMap<>();
    private static final Map<String, List<String>> DOCUMENTS = new ConcurrentHashMap<>();
    private static final Map<String, GetDocumentTextResponse> TEXTS = new ConcurrentHashMap<>();
    private static final Set<String> DAMAGED = ConcurrentHashMap.newKeySet();
    private static final Set<String> DOWN = ConcurrentHashMap.newKeySet();
    private static final List<String> READ = new CopyOnWriteArrayList<>();

    private static final Server SERVER = start();

    private OtherServices() {}

    public static String address() {
        return "static://localhost:" + SERVER.getPort();
    }

    /** They all have the same name, but not the same ID. */
    public static UUID patient() {
        UUID patient = UUID.randomUUID();
        PATIENTS.add(patient.toString());
        return patient;
    }

    public static UUID patientWhoAllowsIt() {
        UUID patient = patient();
        allow(patient);
        return patient;
    }

    public static void allow(UUID patient) {
        ALLOWED.add(patient.toString());
    }

    public static void withdraw(UUID patient) {
        ALLOWED.remove(patient.toString());
    }

    /** patient-service doesn't know them any more. */
    public static void forget(UUID patient) {
        PATIENTS.remove(patient.toString());
    }

    /** @return the login that belongs to this patient */
    public static String loginOf(UUID patient) {
        String login = UUID.randomUUID().toString();
        LOGINS.put(login, patient.toString());
        return login;
    }

    public static UUID document(UUID patient, String... pages) {
        UUID document = UUID.randomUUID();
        change(patient, document, pages);
        DOCUMENTS
                .computeIfAbsent(patient.toString(), _ -> new CopyOnWriteArrayList<>())
                .add(document.toString());
        return document;
    }

    public static void change(UUID patient, UUID document, String... pages) {
        TEXTS.put(
                document.toString(),
                GetDocumentTextResponse.newBuilder()
                        .setFound(true)
                        .setPatientId(patient.toString())
                        .setType("LAB_REPORT")
                        .addAllPages(List.of(pages))
                        .build());
    }

    /** Who is named in it, apart from the patient. */
    public static void name(UUID document, String... names) {
        TEXTS.computeIfPresent(
                document.toString(),
                (_, text) -> text.toBuilder().addAllNames(List.of(names)).build());
    }

    public static void damage(UUID document) {
        DAMAGED.add(document.toString());
    }

    /** How often somebody asked for the text. */
    public static long timesRead(UUID document) {
        return READ.stream().filter(document.toString()::equals).count();
    }

    /** @param service identity, patient or document */
    public static void stop(String service) {
        DOWN.add(service);
    }

    public static void startAll() {
        DOWN.clear();
    }

    private static Server start() {
        try {
            return Grpc.newServerBuilderForPort(0, InsecureServerCredentials.create())
                    .addService(new Identity())
                    .addService(new Patients())
                    .addService(new Documents())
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
        public void checkConsent(CheckConsentRequest request, StreamObserver<CheckConsentResponse> observer) {
            boolean granted =
                    request.getScope() == ConsentScope.AI_ASSISTANT && ALLOWED.contains(request.getPatientId());
            answer(
                    "identity",
                    observer,
                    CheckConsentResponse.newBuilder().setGranted(granted).build());
        }

        @Override
        public void resolveSubject(ResolveSubjectRequest request, StreamObserver<ResolveSubjectResponse> observer) {
            ResolveSubjectResponse.Builder records = ResolveSubjectResponse.newBuilder();
            // A login that nobody linked has no patient ID at all, not an empty one
            Optional.ofNullable(LOGINS.get(request.getSubject())).ifPresent(records::setPatientId);
            answer("identity", observer, records.build());
        }
    }

    private static final class Patients extends PatientLookupServiceGrpc.PatientLookupServiceImplBase {

        @Override
        public void getPatient(GetPatientRequest request, StreamObserver<GetPatientResponse> observer) {
            GetPatientResponse.Builder patient = GetPatientResponse.newBuilder();
            if (PATIENTS.contains(request.getId())) {
                patient.setFound(true)
                        .setId(request.getId())
                        .setMrn(PATIENT_NUMBER)
                        .setFirstName(FIRST_NAME)
                        .setLastName(LAST_NAME);
            }
            answer("patient", observer, patient.build());
        }

        @Override
        public void getPatientContact(
                GetPatientContactRequest request, StreamObserver<GetPatientContactResponse> observer) {
            answer(
                    "patient",
                    observer,
                    GetPatientContactResponse.newBuilder()
                            .setFound(true)
                            .setEmail(EMAIL)
                            .setPhone(PHONE)
                            .build());
        }
    }

    private static final class Documents extends DocumentTextServiceGrpc.DocumentTextServiceImplBase {

        @Override
        public void getDocumentText(GetDocumentTextRequest request, StreamObserver<GetDocumentTextResponse> observer) {
            READ.add(request.getId());
            if (DAMAGED.contains(request.getId())) {
                observer.onError(Status.INTERNAL.asRuntimeException());
                return;
            }
            answer(
                    "document",
                    observer,
                    TEXTS.getOrDefault(request.getId(), GetDocumentTextResponse.getDefaultInstance()));
        }

        @Override
        public void listDocuments(ListDocumentsRequest request, StreamObserver<ListDocumentsResponse> observer) {
            List<String> all = DOCUMENTS.getOrDefault(request.getPatientId(), List.of());
            int from = request.getAfterId().isEmpty() ? 0 : all.indexOf(request.getAfterId()) + 1;
            int to = Math.min(all.size(), from + STEP);
            answer(
                    "document",
                    observer,
                    ListDocumentsResponse.newBuilder()
                            .addAllIds(all.subList(from, to))
                            .setMore(to < all.size())
                            .build());
        }
    }
}

package com.yahyaelomari.healthpack.patient.grpc;

import com.yahyaelomari.healthpack.patient.domain.ContactInfo;
import com.yahyaelomari.healthpack.patient.domain.Patient;
import com.yahyaelomari.healthpack.patient.repository.PatientRepository;
import com.yahyaelomari.healthpack.proto.patient.BatchGetPatientsRequest;
import com.yahyaelomari.healthpack.proto.patient.BatchGetPatientsResponse;
import com.yahyaelomari.healthpack.proto.patient.GetPatientContactRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientContactResponse;
import com.yahyaelomari.healthpack.proto.patient.GetPatientRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.server.service.GrpcService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Internal only, same reasoning as {@code patient.proto}: other services
 * check a patientId is real before acting on it, nobody outside the cluster
 * calls this.
 *
 * <p>Supports single-patient and batch lookups. Batch lookups validate all
 * requested IDs before querying and preserve request order.
 *
 * <p>Only another HealthPack service gets in: ServiceTokenServerAutoConfiguration in
 * healthpack-common refuses every call without a service token.
 */
@GrpcService
public class PatientGrpcService extends PatientLookupServiceGrpc.PatientLookupServiceImplBase {

    private static final Logger LOGGER = LoggerFactory.getLogger(PatientGrpcService.class);

    private final PatientRepository patientRepository;
    private final int batchMax;

    public PatientGrpcService(PatientRepository patientRepository,
                              @Value("${patient.batch.max:100}") int batchMax) {
        this.patientRepository = patientRepository;
        this.batchMax = batchMax;
    }

    @Override
    public void getPatient(GetPatientRequest request, StreamObserver<GetPatientResponse> responseObserver) {
        GetPatientResponse response = patientRepository.findById(UUID.fromString(request.getId()))
                .map(this::toFoundResponse)
                .orElseGet(() -> GetPatientResponse.newBuilder().setFound(false).build());

        responseObserver.onNext(response);
        responseObserver.onCompleted();
    }

    @Override
    public void getPatientContact(
            GetPatientContactRequest request, StreamObserver<GetPatientContactResponse> responseObserver) {
        GetPatientContactResponse response = patientRepository.findById(UUID.fromString(request.getId()))
                .map(PatientGrpcService::toContactResponse)
                .orElseGet(GetPatientContactResponse::getDefaultInstance);

        responseObserver.onNext(response);
        responseObserver.onCompleted();
    }

    @Override
    public void batchGetPatients(BatchGetPatientsRequest request, StreamObserver<BatchGetPatientsResponse> responseObserver) {
        List<String> requestedIds = request.getIdsList();

        // Empty request -> empty OK response
        if (requestedIds.isEmpty()) {
            responseObserver.onNext(BatchGetPatientsResponse.getDefaultInstance());
            responseObserver.onCompleted();
            return;
        }

        // Validate size BEFORE any DB call (counted before de-dup)
        if (requestedIds.size() > batchMax) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("at most " + batchMax + " ids per call")
                    .asRuntimeException());
            return;
        }

        // Validate all IDs are valid UUIDs BEFORE any DB call
        List<UUID> uuids = new ArrayList<>(requestedIds.size());
        for (String id : requestedIds) {
            try {
                uuids.add(UUID.fromString(id));
            } catch (IllegalArgumentException e) {
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription("malformed id")
                        .asRuntimeException());
                return;
            }
        }

        // De-duplicate preserving first-occurrence request order
        LinkedHashSet<UUID> distinctUuids = new LinkedHashSet<>(uuids);

        // One findAllById call with the distinct UUIDs
        List<Patient> patients = patientRepository.findAllById(distinctUuids);

        // Build a map for quick lookup
        Map<UUID, Patient> patientMap = new LinkedHashMap<>();
        for (Patient patient : patients) {
            patientMap.put(patient.getId(), patient);
        }

        // Build response in request order, de-duplicated
        BatchGetPatientsResponse.Builder responseBuilder = BatchGetPatientsResponse.newBuilder();
        for (UUID uuid : distinctUuids) {
            Patient patient = patientMap.get(uuid);
            if (patient != null) {
                responseBuilder.addPatients(toFoundResponse(patient));
            }
        }

        // Missing IDs: distinct requested IDs not found, in request order, as canonical UUID.toString()
        for (UUID uuid : distinctUuids) {
            if (!patientMap.containsKey(uuid)) {
                responseBuilder.addMissingIds(uuid.toString());
            }
        }

        LOGGER.debug("BatchGetPatients: requested={}, found={}, missing={}",
                requestedIds.size(), responseBuilder.getPatientsCount(), responseBuilder.getMissingIdsCount());

        responseObserver.onNext(responseBuilder.build());
        responseObserver.onCompleted();
    }

    private static GetPatientContactResponse toContactResponse(Patient patient) {
        ContactInfo contact = patient.getContact();
        String email = contact == null ? null : contact.getEmail();
        String phone = contact == null ? null : contact.getPhone();
        return GetPatientContactResponse.newBuilder()
                .setFound(true)
                .setEmail(email == null ? "" : email)
                .setPhone(phone == null ? "" : phone)
                .setDoNotContact(patient.isDeceased())
                .build();
    }

    private GetPatientResponse toFoundResponse(Patient patient) {
        return GetPatientResponse.newBuilder()
                .setFound(true)
                .setId(patient.getId().toString())
                .setMrn(patient.getMrn())
                .setFirstName(patient.getFirstName())
                .setLastName(patient.getLastName())
                .setClosed(!patient.getStatus().acceptsNewActivity())
                .build();
    }
}

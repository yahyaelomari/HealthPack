package com.yahyaelomari.healthpack.bff.grpc;

import com.yahyaelomari.healthpack.bff.api.dto.LabValue;
import com.yahyaelomari.healthpack.bff.exception.ServiceUnavailableException;
import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.lab.BatchGetLatestValuesRequest;
import com.yahyaelomari.healthpack.proto.lab.BatchGetLatestValuesResponse;
import com.yahyaelomari.healthpack.proto.lab.LabReportLookupServiceGrpc;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

/** Asks lab-service for the newest value of each test. */
@Component
public class LabValueClient {

    private final LabReportLookupServiceGrpc.LabReportLookupServiceBlockingStub stub;
    private final Duration deadline;

    public LabValueClient(GrpcChannelFactory channels, @Value("${healthpack.grpc.lab.deadline}") Duration deadline) {
        this.stub = LabReportLookupServiceGrpc.newBlockingStub(channels.createChannel("lab"));
        this.deadline = deadline;
    }

    public Map<UUID, List<LabValue>> latest(Collection<UUID> patientIds) {
        BatchGetLatestValuesRequest request = BatchGetLatestValuesRequest.newBuilder()
                .addAllPatientIds(ProtoValues.texts(patientIds))
                .build();
        return GrpcCalls.find(
                        stub,
                        deadline,
                        timed -> timed.batchGetLatestValues(request),
                        cause -> new ServiceUnavailableException("lab", cause))
                .map(BatchGetLatestValuesResponse::getPatientsList)
                .orElse(List.of())
                .stream()
                .collect(Collectors.toMap(
                        patient -> UUID.fromString(patient.getPatientId()),
                        patient -> patient.getValuesList().stream()
                                .map(LabValueClient::read)
                                .toList()));
    }

    private static LabValue read(com.yahyaelomari.healthpack.proto.lab.LabValue value) {
        return new LabValue(
                UUID.fromString(value.getLabOrderId()),
                value.getCode(),
                value.getDisplay(),
                value.getValue(),
                value.getUnit(),
                ProtoValues.orNull(value.hasReferenceLow(), value.getReferenceLow()),
                ProtoValues.orNull(value.hasReferenceHigh(), value.getReferenceHigh()),
                ProtoValues.orNull(value.hasFlag(), value.getFlag()),
                ProtoValues.instant(value.getMeasuredAt()));
    }
}

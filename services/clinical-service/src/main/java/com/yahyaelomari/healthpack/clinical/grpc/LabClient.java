package com.yahyaelomari.healthpack.clinical.grpc;

import com.yahyaelomari.healthpack.clinical.domain.LabOutcome;
import com.yahyaelomari.healthpack.clinical.exception.LabServiceUnavailableException;
import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.lab.GetLabReportRequest;
import com.yahyaelomari.healthpack.proto.lab.GetLabReportResponse;
import com.yahyaelomari.healthpack.proto.lab.LabReportLookupServiceGrpc;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

// "lab" matches spring.grpc.client.channel.lab.target in application.properties
@Component
public class LabClient {

    private final LabReportLookupServiceGrpc.LabReportLookupServiceBlockingStub stub;
    private final Duration deadline;

    public LabClient(GrpcChannelFactory channels, @Value("${healthpack.grpc.lab.deadline}") Duration deadline) {
        this.stub = LabReportLookupServiceGrpc.newBlockingStub(channels.createChannel("lab"));
        this.deadline = deadline;
    }

    /** @return empty when there is no such order, or no result yet */
    public Optional<ReportedTest> reportOf(UUID labOrderId) {
        GetLabReportRequest request = GetLabReportRequest.newBuilder()
                .setLabOrderId(labOrderId.toString())
                .build();
        return GrpcCalls.find(stub, deadline, timed -> timed.getLabReport(request), LabServiceUnavailableException::new)
                .filter(GetLabReportResponse::getFound)
                .map(report -> new ReportedTest(report.getCode(), report.getDisplay(), outcomeOf(report)));
    }

    private static LabOutcome outcomeOf(GetLabReportResponse report) {
        return switch (report.getOutcome()) {
            case NORMAL -> LabOutcome.NORMAL;
            case ABNORMAL -> LabOutcome.ABNORMAL;
            case CRITICAL -> LabOutcome.CRITICAL;
            case OUTCOME_UNSPECIFIED, UNRECOGNIZED -> null;
        };
    }
}

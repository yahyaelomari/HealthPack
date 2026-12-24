package com.yahyaelomari.healthpack.ai.grpc;

import com.yahyaelomari.healthpack.ai.exception.UnavailableException;
import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.document.DocumentTextServiceGrpc;
import com.yahyaelomari.healthpack.proto.document.DocumentTextServiceGrpc.DocumentTextServiceBlockingStub;
import com.yahyaelomari.healthpack.proto.document.GetDocumentTextRequest;
import com.yahyaelomari.healthpack.proto.document.GetDocumentTextResponse;
import com.yahyaelomari.healthpack.proto.document.ListDocumentsRequest;
import com.yahyaelomari.healthpack.proto.document.ListDocumentsResponse;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import jakarta.annotation.Nullable;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

/** Asks document-service which documents a patient has, and what they say. */
@Slf4j
@Component
public class DocumentClient {

    private final DocumentTextServiceBlockingStub stub;
    private final Duration deadline;

    public DocumentClient(
            GrpcChannelFactory channels, @Value("${healthpack.grpc.document.deadline}") Duration deadline) {
        this.stub = DocumentTextServiceGrpc.newBlockingStub(channels.createChannel("document"));
        this.deadline = deadline;
    }

    /** @return empty when there is no such document, or its file is lost or damaged. Asking again doesn't change that */
    public Optional<DocumentText> textOf(UUID documentId) {
        GetDocumentTextRequest request =
                GetDocumentTextRequest.newBuilder().setId(documentId.toString()).build();
        try {
            return ask(timed -> timed.getDocumentText(request))
                    .filter(GetDocumentTextResponse::getFound)
                    .map(document -> new DocumentText(
                            UUID.fromString(document.getPatientId()),
                            document.getPagesList(),
                            document.getNamesList()));
        } catch (StatusRuntimeException e) {
            if (e.getStatus().getCode() != Status.Code.INTERNAL) {
                throw e;
            }
            log.error("document-service can't read document {}: {}", documentId, e.getStatus());
            return Optional.empty();
        }
    }

    /** @param after the last ID of the step before, or null to start */
    public DocumentIds documentsOf(UUID patientId, @Nullable UUID after) {
        ListDocumentsRequest request = ListDocumentsRequest.newBuilder()
                .setPatientId(patientId.toString())
                .setAfterId(after == null ? "" : after.toString())
                .build();
        ListDocumentsResponse found =
                ask(timed -> timed.listDocuments(request)).orElseGet(ListDocumentsResponse::getDefaultInstance);
        List<UUID> ids = found.getIdsList().stream().map(UUID::fromString).toList();
        return new DocumentIds(ids, found.getMore());
    }

    private <R> Optional<R> ask(Function<DocumentTextServiceBlockingStub, R> call) {
        return GrpcCalls.find(
                stub, deadline, call, e -> new UnavailableException("document-service is not answering", e));
    }
}

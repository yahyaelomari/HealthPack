package com.yahyaelomari.healthpack.document.grpc;

import com.yahyaelomari.healthpack.common.grpc.RequestedIds;
import com.yahyaelomari.healthpack.document.domain.StoredDocument;
import com.yahyaelomari.healthpack.document.exception.SchedulingServiceUnavailableException;
import com.yahyaelomari.healthpack.document.exception.UnusableFileException;
import com.yahyaelomari.healthpack.document.repository.StoredDocumentRepository;
import com.yahyaelomari.healthpack.document.service.DocumentNames;
import com.yahyaelomari.healthpack.document.service.DocumentTexts;
import com.yahyaelomari.healthpack.proto.document.DocumentTextServiceGrpc;
import com.yahyaelomari.healthpack.proto.document.GetDocumentTextRequest;
import com.yahyaelomari.healthpack.proto.document.GetDocumentTextResponse;
import com.yahyaelomari.healthpack.proto.document.ListDocumentsRequest;
import com.yahyaelomari.healthpack.proto.document.ListDocumentsResponse;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Window;
import org.springframework.grpc.server.service.GrpcService;
import software.amazon.awssdk.core.exception.SdkException;

/**
 * Tells ai-service what documents say, as document.proto describes. Only a HealthPack service gets in:
 * ServiceTokenServerAutoConfiguration in healthpack-common refuses every call without a service token.
 */
@Slf4j
@GrpcService
@RequiredArgsConstructor
public class DocumentTextGrpcService extends DocumentTextServiceGrpc.DocumentTextServiceImplBase {

    private final StoredDocumentRepository documents;
    private final DocumentTexts texts;
    private final DocumentNames names;

    @Override
    public void getDocumentText(GetDocumentTextRequest request, StreamObserver<GetDocumentTextResponse> answer) {
        answer(
                answer,
                () -> documents
                        .findById(idOf(request.getId()))
                        .map(this::textOf)
                        .orElseGet(GetDocumentTextResponse::getDefaultInstance));
    }

    @Override
    public void listDocuments(ListDocumentsRequest request, StreamObserver<ListDocumentsResponse> answer) {
        answer(answer, () -> {
            UUID patientId = idOf(request.getPatientId());
            Window<StoredDocument> found = documents.findFirst100ByPatientIdOrderByCreatedAtAscIdAsc(
                    patientId, positionAfter(request.getAfterId(), patientId));
            return ListDocumentsResponse.newBuilder()
                    .addAllIds(found.stream()
                            .map(document -> document.getId().toString())
                            .toList())
                    .setMore(found.hasNext())
                    .build();
        });
    }

    private GetDocumentTextResponse textOf(StoredDocument document) {
        try {
            return GetDocumentTextResponse.newBuilder()
                    .setFound(true)
                    .setPatientId(document.getPatientId().toString())
                    .setType(document.getType().name())
                    .addAllPages(texts.pagesOf(document))
                    .addAllNames(names.in(document))
                    .build();
        } catch (UnusableFileException e) {
            log.error("A text can't be read: {}", e.getMessage());
            throw Status.INTERNAL.withDescription("the file is lost or damaged").asRuntimeException();
        } catch (SchedulingServiceUnavailableException _) {
            throw Status.UNAVAILABLE
                    .withDescription("nobody can say who is named in it")
                    .asRuntimeException();
        } catch (SdkException e) {
            log.warn(
                    "The storage gave no file for document {}: {}",
                    document.getId(),
                    e.getClass().getSimpleName());
            throw Status.UNAVAILABLE
                    .withDescription("the storage is not answering")
                    .asRuntimeException();
        }
    }

    /**
     * Documents are never deleted, so an ID that isn't there is a mistake. An empty list would hide it: the caller would
     * think that it has read everything.
     */
    private ScrollPosition positionAfter(String afterId, UUID patientId) {
        if (afterId.isEmpty()) {
            return ScrollPosition.keyset();
        }
        return documents
                .findById(idOf(afterId))
                .filter(last -> last.getPatientId().equals(patientId))
                .map(last -> ScrollPosition.forward(Map.of("createdAt", last.getCreatedAt(), "id", last.getId())))
                .orElseThrow(() -> Status.INVALID_ARGUMENT
                        .withDescription("after_id is not a document of this patient")
                        .asRuntimeException());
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
}

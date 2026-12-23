package com.yahyaelomari.healthpack.common.terminology;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.proto.terminology.Code;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import com.yahyaelomari.healthpack.proto.terminology.ConceptInfo;
import com.yahyaelomari.healthpack.proto.terminology.LookUpConceptsRequest;
import com.yahyaelomari.healthpack.proto.terminology.LookUpConceptsResponse;
import com.yahyaelomari.healthpack.proto.terminology.TerminologyServiceGrpc;
import com.yahyaelomari.healthpack.proto.terminology.Vocabulary;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Against a fake terminology-service that speaks real gRPC. */
class CodeLookupTest {

    private Server server;
    private ManagedChannel channel;
    private CodeLookup codes;

    @BeforeEach
    void startServer() throws IOException {
        String name = UUID.randomUUID().toString();
        server = InProcessServerBuilder.forName(name)
                .addService(new FakeTerminologyService())
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).build();
        codes = new CodeLookup(channel, Duration.ofSeconds(1));
    }

    @AfterEach
    void stopServer() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @Test
    void aKnownCodeComesWithItsOfficialText() {
        assertThat(codes.require(ConceptCategory.DIAGNOSIS, "I10"))
                .isEqualTo(new CodedConcept("I10", "Essential (primary) hypertension", null));
        assertThat(codes.require(ConceptCategory.MEASUREMENT, "29463-7"))
                .isEqualTo(new CodedConcept("29463-7", "Body weight", "kg"));
    }

    @Test
    void aCodeThatDoesNotExistIsRefused() {
        assertThatThrownBy(() -> codes.require(ConceptCategory.DIAGNOSIS, "X00.0"))
                .isInstanceOf(UnknownCodeException.class)
                .hasMessageContaining("No diagnosis has the code X00.0");
    }

    @Test
    void aWithdrawnCodeIsRefused() {
        assertThatThrownBy(() -> codes.require(ConceptCategory.DIAGNOSIS, "Z99.99"))
                .isInstanceOf(UnknownCodeException.class);
    }

    @Test
    void aPanelIsNotAMeasurement() {
        assertThat(codes.require(ConceptCategory.PANEL, "24331-1").display()).startsWith("Lipid");
        assertThatThrownBy(() -> codes.require(ConceptCategory.MEASUREMENT, "24331-1"))
                .isInstanceOf(UnknownCodeException.class);
    }

    @Test
    void aCodeCanBeOneOfSeveralThings() {
        Set<ConceptCategory> tests = EnumSet.of(ConceptCategory.PANEL, ConceptCategory.MEASUREMENT);

        assertThat(codes.require(tests, "24331-1").code()).isEqualTo("24331-1");
        assertThat(codes.require(tests, "29463-7").code()).isEqualTo("29463-7");
        assertThatThrownBy(() -> codes.require(tests, "0-0"))
                .hasMessageContaining("No measurement or panel has the code 0-0");
    }

    @Test
    void ofSeveralCodesTheUsableOnesAreFound() {
        assertThat(codes.find(Set.of(ConceptCategory.DIAGNOSIS), List.of("I10", "X00.0", "Z99.99")))
                .containsOnlyKeys("I10");
    }

    @ParameterizedTest
    @ValueSource(strings = {"down", "hanging"})
    void anOutageIsNotMistakenForAnUnknownCode(String code) {
        assertThatThrownBy(() -> codes.require(ConceptCategory.DIAGNOSIS, code))
                .isInstanceOf(TerminologyUnavailableException.class);
    }

    @Test
    void anyOtherErrorIsNotHidden() {
        assertThatThrownBy(() -> codes.require(ConceptCategory.DIAGNOSIS, "broken"))
                .isInstanceOf(StatusRuntimeException.class);
    }

    @ParameterizedTest
    @EnumSource(
            mode = EnumSource.Mode.EXCLUDE,
            names = {"CONCEPT_CATEGORY_UNSPECIFIED", "UNRECOGNIZED"})
    void everyCategoryHasAVocabulary(ConceptCategory category) {
        assertThat(codes.find(Set.of(category), List.of("anything"))).isEmpty();
    }

    private static class FakeTerminologyService extends TerminologyServiceGrpc.TerminologyServiceImplBase {

        private static final List<ConceptInfo> KNOWN = List.of(
                concept(Vocabulary.ICD10CM, "I10", ConceptCategory.DIAGNOSIS, "Essential (primary) hypertension")
                        .build(),
                concept(Vocabulary.ICD10CM, "Z99.99", ConceptCategory.DIAGNOSIS, "Withdrawn")
                        .setActive(false)
                        .build(),
                concept(Vocabulary.LOINC, "29463-7", ConceptCategory.MEASUREMENT, "Body weight")
                        .setUnit("kg")
                        .build(),
                concept(Vocabulary.LOINC, "24331-1", ConceptCategory.PANEL, "Lipid 1996 panel - Serum or Plasma")
                        .build());

        @Override
        public void lookUpConcepts(LookUpConceptsRequest request, StreamObserver<LookUpConceptsResponse> answer) {
            switch (request.getCodes(0).getCode()) {
                case "down" -> answer.onError(Status.UNAVAILABLE.asRuntimeException());
                case "broken" -> answer.onError(Status.INTERNAL.asRuntimeException());
                case "hanging" -> {} // only the client's deadline ends the call
                default -> {
                    answer.onNext(LookUpConceptsResponse.newBuilder()
                            .addAllConcepts(KNOWN.stream()
                                    .filter(concept -> request.getCodesList()
                                            .contains(Code.newBuilder()
                                                    .setVocabulary(concept.getVocabulary())
                                                    .setCode(concept.getCode())
                                                    .build()))
                                    .toList())
                            .build());
                    answer.onCompleted();
                }
            }
        }

        private static ConceptInfo.Builder concept(
                Vocabulary vocabulary, String code, ConceptCategory category, String display) {
            return ConceptInfo.newBuilder()
                    .setVocabulary(vocabulary)
                    .setCode(code)
                    .setCategory(category)
                    .setDisplay(display)
                    .setActive(true);
        }
    }
}

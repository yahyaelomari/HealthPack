package com.yahyaelomari.healthpack.terminology.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.proto.terminology.CheckInteractionsRequest;
import com.yahyaelomari.healthpack.proto.terminology.CheckInteractionsResponse;
import com.yahyaelomari.healthpack.proto.terminology.Code;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import com.yahyaelomari.healthpack.proto.terminology.ConceptInfo;
import com.yahyaelomari.healthpack.proto.terminology.DrugInteraction;
import com.yahyaelomari.healthpack.proto.terminology.LookUpConceptsRequest;
import com.yahyaelomari.healthpack.proto.terminology.LookUpConceptsResponse;
import com.yahyaelomari.healthpack.proto.terminology.SearchConceptsRequest;
import com.yahyaelomari.healthpack.proto.terminology.TerminologyServiceGrpc;
import com.yahyaelomari.healthpack.proto.terminology.TerminologyServiceGrpc.TerminologyServiceBlockingStub;
import com.yahyaelomari.healthpack.proto.terminology.Vocabulary;
import com.yahyaelomari.healthpack.terminology.domain.Category;
import com.yahyaelomari.healthpack.terminology.domain.CodeSystem;
import com.yahyaelomari.healthpack.terminology.domain.Severity;
import com.yahyaelomari.healthpack.terminology.support.AbstractIntegrationTest;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.AutoConfigureTestGrpcTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.grpc.client.interceptor.security.BearerTokenAuthenticationInterceptor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Asks as another service does. The codes are the ones that a new installation has. */
@SpringBootTest
@AutoConfigureTestGrpcTransport
class TerminologyGrpcServiceTest extends AbstractIntegrationTest {

    private static final Code WEIGHT = code(Vocabulary.LOINC, "29463-7");
    private static final Code WARFARIN = code(Vocabulary.RXNORM, "11289");

    @Autowired
    private GrpcChannelFactory channels;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void aWithdrawnCode() {
        jdbc.sql("""
                INSERT INTO concept (system, code, category, display, active)
                VALUES ('ICD10CM', 'Z99.99', 'DIAGNOSIS', 'Withdrawn hypertension', false) ON CONFLICT DO NOTHING""").update();
    }

    @Test
    void knownCodesComeBackInTheOrderOfTheRequestAndTheOthersAreListed() {
        Code nonsense = code(Vocabulary.ICD10CM, "X00.0");
        // The same characters, but in another vocabulary
        Code elsewhere = code(Vocabulary.LOINC, "11289");

        LookUpConceptsResponse answer = lookUp(WARFARIN, nonsense, WEIGHT, elsewhere, WARFARIN);

        assertThat(answer.getUnknownList()).containsExactly(nonsense, elsewhere);
        assertThat(answer.getConceptsList())
                .containsExactly(
                        ConceptInfo.newBuilder()
                                .setVocabulary(Vocabulary.RXNORM)
                                .setCode("11289")
                                .setCategory(ConceptCategory.INGREDIENT)
                                .setDisplay("warfarin")
                                .setActive(true)
                                .build(),
                        ConceptInfo.newBuilder()
                                .setVocabulary(Vocabulary.LOINC)
                                .setCode("29463-7")
                                .setCategory(ConceptCategory.MEASUREMENT)
                                .setDisplay("Body weight")
                                .setActive(true)
                                .setUnit("kg")
                                .build());
    }

    @Test
    void aWithdrawnCodeIsStillExplained() {
        ConceptInfo withdrawn = lookUp(code(Vocabulary.ICD10CM, "Z99.99")).getConcepts(0);

        assertThat(withdrawn.getActive()).isFalse();
        assertThat(withdrawn.getDisplay()).isEqualTo("Withdrawn hypertension");
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource({
        "DIAGNOSIS, hypertension, I10",
        "DIAGNOSIS, HYPERtension prim, I10",
        "DIAGNOSIS, i10, I10",
        "DIAGNOSIS, e119, E11.9",
        "DIAGNOSIS, type 1 diabetes, E10.9",
        "MEASUREMENT, 2345, 2345-7",
        "MEASUREMENT, body weight, 29463-7",
        "PANEL, metabolic, 24321-2",
        "DRUG, warfarin, 855332",
        "INGREDIENT, warfarin, 11289",
    })
    void theBestMatchComesFirst(ConceptCategory category, String text, String expected) {
        assertThat(search(category, text)).first().isEqualTo(expected);
    }

    @Test
    void codesThatBeginLikeTheTextAreSortedByCode() {
        assertThat(search(ConceptCategory.DIAGNOSIS, "e11")).containsExactly("E11.65", "E11.9");
    }

    @Test
    void aSearchFindsNothingThatDoesNotFit() {
        assertThat(search(ConceptCategory.DIAGNOSIS, "warfarin")).isEmpty();
        assertThat(search(ConceptCategory.DIAGNOSIS, "hypertension broken")).isEmpty();
        assertThat(search(ConceptCategory.DIAGNOSIS, "withdrawn")).isEmpty();
        assertThat(search(ConceptCategory.DIAGNOSIS, "hy")).isEmpty();
        assertThat(search(ConceptCategory.DIAGNOSIS, "")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"%%%", "___", "\\\\\\", "' OR 1=1 --", "%'; DROP TABLE concept; --"})
    void specialCharactersAreOnlyText(String text) {
        assertThat(search(ConceptCategory.DIAGNOSIS, text)).isEmpty();
    }

    @Test
    void theNumberOfResultsIsLimited() {
        assertThat(stubAs("SERVICE")
                        .searchConcepts(SearchConceptsRequest.newBuilder()
                                .setCategory(ConceptCategory.DRUG)
                                .setText("oral")
                                .setLimit(3)
                                .build())
                        .getConceptsList())
                .hasSize(3);
        assertThat(search(ConceptCategory.DRUG, "oral")).hasSize(20);
    }

    @Test
    void drugsThatActOnEachOtherAreFoundThroughTheirIngredients() {
        // Warfarin tablets, tablets with sulfamethoxazole and trimethoprim, and amoxicillin, which is harmless here
        CheckInteractionsResponse answer = check("855332", "198335", "308191");

        assertThat(answer.getUnknownList()).isEmpty();
        assertThat(answer.getInteractionsList()).singleElement().satisfies(found -> {
            assertThat(List.of(found.getRxnormCodeA(), found.getRxnormCodeB()))
                    .containsExactlyInAnyOrder("855332", "198335");
            assertThat(List.of(found.getIngredientA(), found.getIngredientB()))
                    .containsExactlyInAnyOrder("warfarin", "sulfamethoxazole");
            assertThat(found.getSeverity()).isEqualTo(DrugInteraction.Severity.MAJOR);
            assertThat(found.getEffect()).contains("INR");
        });
    }

    @Test
    void theWorstInteractionComesFirst() {
        // Simvastatin with amlodipine, amiodarone and clarithromycin
        assertThat(check("36567", "17767", "703", "21212").getInteractionsList())
                .extracting(DrugInteraction::getSeverity)
                .startsWith(DrugInteraction.Severity.CONTRAINDICATED)
                .endsWith(DrugInteraction.Severity.MODERATE)
                .isSorted();
    }

    @Test
    void theOrderOfTheQuestionDoesNotMatter() {
        assertThat(check("11289", "1191").getInteractionsList())
                .hasSize(1)
                .isEqualTo(check("1191", "11289").getInteractionsList());
    }

    @Test
    void aDrugDoesNotActOnItself() {
        assertThat(check("855332", "855332")).isEqualTo(CheckInteractionsResponse.getDefaultInstance());
    }

    @Test
    void aDrugThatNobodyKnowsIsReported() {
        assertThat(check("855332", "999999999").getUnknownList()).containsExactly("999999999");
    }

    @ParameterizedTest
    @EnumSource
    void everySeverityHasACounterpart(Severity severity) {
        assertThat(DrugInteraction.Severity.valueOf(severity.name())).isNotNull();
    }

    @Test
    void aBadRequestIsRefused() {
        TerminologyServiceBlockingStub stub = stubAs("SERVICE");
        LookUpConceptsRequest tooMany = LookUpConceptsRequest.newBuilder()
                .addAllCodes(Collections.nCopies(101, WEIGHT))
                .build();
        LookUpConceptsRequest noVocabulary = LookUpConceptsRequest.newBuilder()
                .addCodes(Code.newBuilder().setCode("I10"))
                .build();
        SearchConceptsRequest noCategory =
                SearchConceptsRequest.newBuilder().setText("hypertension").build();
        SearchConceptsRequest tooManyResults = SearchConceptsRequest.newBuilder()
                .setCategory(ConceptCategory.DRUG)
                .setText("oral")
                .setLimit(51)
                .build();

        assertRefused(() -> stub.lookUpConcepts(tooMany), Status.Code.INVALID_ARGUMENT);
        assertRefused(() -> stub.lookUpConcepts(noVocabulary), Status.Code.INVALID_ARGUMENT);
        assertRefused(() -> check("855332"), Status.Code.INVALID_ARGUMENT);
        assertRefused(
                () -> check(Collections.nCopies(101, "855332").toArray(String[]::new)), Status.Code.INVALID_ARGUMENT);
        assertRefused(() -> stub.searchConcepts(noCategory), Status.Code.INVALID_ARGUMENT);
        assertRefused(() -> stub.searchConcepts(tooManyResults), Status.Code.INVALID_ARGUMENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATIENT", "PRACTITIONER", "ADMIN"})
    void aPersonIsRefused(String role) {
        TerminologyServiceBlockingStub stub = stubAs(role);

        assertRefused(
                () -> stub.lookUpConcepts(LookUpConceptsRequest.getDefaultInstance()), Status.Code.PERMISSION_DENIED);
    }

    @ParameterizedTest
    @EnumSource
    void everyCodeSystemHasACounterpart(CodeSystem system) {
        assertThat(Vocabulary.valueOf(system.name())).isNotNull();
    }

    @ParameterizedTest
    @EnumSource
    void everyCategoryHasACounterpart(Category category) {
        assertThat(ConceptCategory.valueOf(category.name())).isNotNull();
    }

    private LookUpConceptsResponse lookUp(Code... codes) {
        return stubAs("SERVICE")
                .lookUpConcepts(LookUpConceptsRequest.newBuilder()
                        .addAllCodes(List.of(codes))
                        .build());
    }

    private CheckInteractionsResponse check(String... codes) {
        return stubAs("SERVICE")
                .checkInteractions(CheckInteractionsRequest.newBuilder()
                        .addAllRxnormCodes(List.of(codes))
                        .build());
    }

    private List<String> search(ConceptCategory category, String text) {
        return stubAs("SERVICE")
                .searchConcepts(SearchConceptsRequest.newBuilder()
                        .setCategory(category)
                        .setText(text)
                        .build())
                .getConceptsList()
                .stream()
                .map(ConceptInfo::getCode)
                .toList();
    }

    private TerminologyServiceBlockingStub stubAs(String role) {
        when(jwtDecoder.decode(role))
                .thenReturn(Jwt.withTokenValue(role)
                        .header("alg", "none")
                        .subject(role)
                        .claim("realm_access", Map.of("roles", List.of(role)))
                        .build());
        return TerminologyServiceGrpc.newBlockingStub(channels.createChannel("terminology"))
                .withDeadlineAfter(5, TimeUnit.SECONDS)
                .withInterceptors(new BearerTokenAuthenticationInterceptor(role));
    }

    private static Code code(Vocabulary vocabulary, String code) {
        return Code.newBuilder().setVocabulary(vocabulary).setCode(code).build();
    }

    private static void assertRefused(ThrowingCallable call, Status.Code expected) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        ex -> assertThat(ex.getStatus().getCode()).isEqualTo(expected));
    }
}

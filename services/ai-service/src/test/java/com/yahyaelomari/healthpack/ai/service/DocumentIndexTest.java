package com.yahyaelomari.healthpack.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.ai.exception.UnavailableException;
import com.yahyaelomari.healthpack.ai.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.ai.support.OtherServices;
import com.yahyaelomari.healthpack.ai.support.Stored;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.simple.JdbcClient;

/** What is read and what never is, with the real database, and stand-ins for the other services and Voyage. */
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class DocumentIndexTest extends AbstractIntegrationTest {

    @Autowired
    private DocumentIndex index;

    @Autowired
    private AssistantMemory memory;

    @Autowired
    private JdbcClient jdbc;

    private Stored stored;

    @BeforeEach
    void look() {
        stored = new Stored(jdbc);
    }

    @Test
    void aDocumentIsSavedInPiecesThatKnowTheirPage() {
        UUID patient = OtherServices.patientWhoAllowsIt();
        String longPage = "A sentence about the treatment of the knee.\n".repeat(50);
        UUID document = OtherServices.document(patient, "Potassium was normal.", longPage, " ", "Come back in May.");

        index.read(patient, document);

        assertThat(stored.pagesOf(document)).containsExactly(1, 2, 2, 4);
        assertThat(stored.piecesOf(patient)).startsWith("Potassium was normal.").endsWith("Come back in May.");
    }

    @Test
    void noNameLeavesForVoyageOrIsSaved() {
        UUID patient = OtherServices.patientWhoAllowsIt();
        UUID document = OtherServices.document(patient, """
                Lab report
                Patient Zoé Van Der Berg (P-2026-000123)
                Ordered by Karim Haddad
                ZOE VAN DER BERG, born on 3 March 1961, +32 470 12 34 56
                Potassium 4.1 mmol/L""");

        index.read(patient, document);

        String expected = """
                Lab report
                Patient [name] ([patient number])
                Ordered by [name]
                [name], born on [birth date], [phone]
                Potassium 4.1 mmol/L""";
        assertThat(stored.piecesOf(patient)).containsExactly(expected);
        assertThat(VOYAGE.texts()).containsExactly(expected);
    }

    /** In the middle of a sentence nothing shows that it is a name. So document-service has to say who it is. */
    @Test
    void theNameOfAPractitionerInASentenceDoesNotLeaveEither() {
        UUID patient = OtherServices.patientWhoAllowsIt();
        UUID document = OtherServices.document(
                patient,
                "Ask Lena Moreau before you change the dose.",
                "Moreau saw you twice.\nThen MOREAU LENA called.");
        OtherServices.name(document, "Dr Lena Moreau");

        index.read(patient, document);

        List<String> expected =
                List.of("Ask [name] before you change the dose.", "[name] saw you twice.\nThen [name] called.");
        assertThat(stored.piecesOf(patient)).containsExactlyElementsOf(expected);
        assertThat(VOYAGE.texts()).containsExactlyElementsOf(expected);
    }

    @Test
    void theNamesOfOneDocumentDoNotCountForTheNext() {
        UUID patient = OtherServices.patientWhoAllowsIt();
        UUID first = OtherServices.document(patient, "Rose Grant ordered it.");
        OtherServices.name(first, "Rose Grant");
        UUID second = OtherServices.document(patient, "A Rose is a flower.");

        index.read(patient, first);
        index.read(patient, second);

        assertThat(VOYAGE.texts()).containsExactly("[name] ordered it.", "A Rose is a flower.");
    }

    @Test
    void nothingIsReadWithoutConsent() {
        UUID patient = OtherServices.patient();
        UUID document = OtherServices.document(patient, "Potassium was normal.");

        index.read(patient, document);
        index.readAll(patient);

        assertThat(OtherServices.timesRead(document)).isZero();
        assertThat(VOYAGE.requests()).isEmpty();
        assertThat(stored.piecesOf(patient)).isEmpty();
    }

    @Test
    void readingAgainReplacesThePieces() {
        UUID patient = OtherServices.patientWhoAllowsIt();
        UUID document = OtherServices.document(patient, "First page.", "Second page.");
        index.read(patient, document);

        OtherServices.change(patient, document, "Corrected page.");
        index.read(patient, document);

        assertThat(stored.piecesOf(patient)).containsExactly("Corrected page.");
    }

    /**
     * The race: the pieces are on their way when the patient takes the consent back, and the fact about that has been
     * handled before they arrive. There is no other fact that would erase them.
     */
    @Test
    void aWithdrawalWhileADocumentIsReadLeavesNothing() {
        UUID patient = OtherServices.patientWhoAllowsIt();
        UUID document = OtherServices.document(patient, "Potassium was normal.");
        VOYAGE.whileItThinks(() -> {
            OtherServices.withdraw(patient);
            memory.erase(patient);
        });

        index.read(patient, document);

        assertThat(VOYAGE.requests()).hasSize(1);
        assertThat(stored.piecesOf(patient)).isEmpty();
    }

    /** The same race, and nobody answers the second look. The pieces are there, until Kafka brings the fact again. */
    @Test
    void whenNobodyKnowsAboutTheConsentTheDocumentIsNotDone() {
        UUID patient = OtherServices.patientWhoAllowsIt();
        UUID document = OtherServices.document(patient, "Potassium was normal.");
        VOYAGE.whileItThinks(() -> {
            OtherServices.withdraw(patient);
            memory.erase(patient);
            OtherServices.stop("identity");
        });
        assertThatThrownBy(() -> index.read(patient, document)).isInstanceOf(UnavailableException.class);
        assertThat(stored.piecesOf(patient)).hasSize(1);

        OtherServices.startAll();
        index.read(patient, document);

        assertThat(stored.piecesOf(patient)).isEmpty();
    }

    @Test
    void anErasureTakesTheQuestionsTooAndNothingOfOthers() {
        UUID patient = OtherServices.patientWhoAllowsIt();
        UUID other = OtherServices.patientWhoAllowsIt();
        for (UUID each : List.of(patient, other)) {
            index.read(each, OtherServices.document(each, "Potassium was normal."));
            stored.question(each, "How was my potassium?", Instant.now());
        }

        memory.erase(patient);

        assertThat(stored.piecesOf(patient)).isEmpty();
        assertThat(stored.questionsOf(patient)).isZero();
        assertThat(stored.piecesOf(other)).hasSize(1);
        assertThat(stored.questionsOf(other)).isEqualTo(1);
    }

    @Test
    void allDocumentsAreReadInSteps() {
        UUID patient = OtherServices.patientWhoAllowsIt();
        for (int number = 1; number <= 5; number++) {
            OtherServices.document(patient, "Document " + number);
        }

        index.readAll(patient);

        assertThat(stored.piecesOf(patient))
                .containsExactlyInAnyOrder("Document 1", "Document 2", "Document 3", "Document 4", "Document 5");
    }

    @Test
    void theNextTryGoesOnWhereTheLastOneStopped() {
        UUID patient = OtherServices.patientWhoAllowsIt();
        UUID first = OtherServices.document(patient, "Document 1");
        UUID second = OtherServices.document(patient, "Document 2");
        VOYAGE.whileItThinks(() -> {
            if (VOYAGE.requests().size() == 2) {
                VOYAGE.failsWith(401);
            }
        });
        assertThatThrownBy(() -> index.readAll(patient)).isInstanceOf(UnavailableException.class);

        index.readAll(patient);

        assertThat(stored.piecesOf(patient)).containsExactlyInAnyOrder("Document 1", "Document 2");
        assertThat(OtherServices.timesRead(first)).isEqualTo(1);
        assertThat(OtherServices.timesRead(second)).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"identity", "patient", "document"})
    void whenAServiceIsDownTheDocumentIsNotDone(String service) {
        UUID patient = OtherServices.patientWhoAllowsIt();
        UUID document = OtherServices.document(patient, "Potassium was normal.");
        OtherServices.stop(service);

        assertThatThrownBy(() -> index.read(patient, document)).isInstanceOf(UnavailableException.class);

        assertThat(VOYAGE.requests()).isEmpty();
    }

    /** One bad document must not hold up all the others behind it. */
    @Test
    void whatCanNeverBeReadIsSkippedAndNamedInTheLog(CapturedOutput log) {
        UUID patient = OtherServices.patientWhoAllowsIt();
        UUID unknown = UUID.randomUUID();
        UUID ofAnother = OtherServices.document(OtherServices.patientWhoAllowsIt(), "Not theirs.");
        UUID damaged = OtherServices.document(patient, "Lost.");
        OtherServices.damage(damaged);
        UUID empty = OtherServices.document(patient, " ");
        UUID refused = OtherServices.document(patient, "Something that Voyage refuses.");

        index.read(patient, unknown);
        index.read(patient, ofAnother);
        index.read(patient, damaged);
        index.read(patient, empty);
        VOYAGE.failsWith(400);
        index.read(patient, refused);

        assertThat(stored.piecesOf(patient)).isEmpty();
        assertThat(log)
                .contains(
                        unknown.toString(),
                        ofAnother.toString(),
                        damaged.toString(),
                        empty.toString(),
                        refused.toString())
                .doesNotContain("Something that Voyage refuses");
    }

    @Test
    void aPatientWhoseNameNobodyKnowsHasNothingRead() {
        UUID patient = OtherServices.patientWhoAllowsIt();
        UUID document = OtherServices.document(patient, "Potassium was normal.");
        OtherServices.forget(patient);

        index.read(patient, document);

        assertThat(VOYAGE.requests()).isEmpty();
        assertThat(stored.piecesOf(patient)).isEmpty();
    }
}

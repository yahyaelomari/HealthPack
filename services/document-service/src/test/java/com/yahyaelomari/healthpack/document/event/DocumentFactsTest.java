package com.yahyaelomari.healthpack.document.event;

import static com.yahyaelomari.healthpack.document.support.Broker.publishedAbout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.domain.PdfFile;
import com.yahyaelomari.healthpack.document.domain.StoredDocument;
import com.yahyaelomari.healthpack.document.repository.DocumentJobRepository;
import com.yahyaelomari.healthpack.document.repository.StoredDocumentRepository;
import com.yahyaelomari.healthpack.document.service.DocumentJobs;
import com.yahyaelomari.healthpack.document.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.document.support.Broker;
import com.yahyaelomari.healthpack.document.support.TestDocuments;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** From a finished document to the topic in a real Kafka, compared with the example that the readers' tests use. */
@SpringBootTest(
        properties = {
            "healthpack.scheduled-jobs.enabled=true",
            "healthpack.outbox.interval=100ms",
            "spring.rabbitmq.listener.simple.auto-startup=false"
        })
@DirtiesContext // otherwise its jobs go on next to the tests that follow
class DocumentFactsTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = Broker.KAFKA;

    private static final List<String> NEW_IN_EVERY_RUN = List.of("id", "time", "correlationid", "subject");

    @Autowired
    private DocumentJobs starter;

    @Autowired
    private DocumentJobRepository jobs;

    @Autowired
    private StoredDocumentRepository documents;

    @AfterEach
    void leaveNothingBehind() {
        TestDocuments.deleteAll(documents, jobs);
    }

    @Test
    void readersHearOnceThatThereIsADocumentAndNotWhereItsFileIs() throws IOException {
        JsonNode example = JsonMapper.shared()
                .readTree(new ClassPathResource("events/documents.json").getInputStream())
                .get(0);
        UUID patient = UUID.fromString(example.at("/data/patientId").asString());
        PdfFile file = TestDocuments.anyFile();

        StoredDocument document = TestDocuments.stored(starter, documents, DocumentType.LAB_REPORT, patient, file);
        // Another copy of the service was a moment slower. Its document isn't saved, and neither is the fact
        UUID job = document.getJobId();
        PdfFile late = TestDocuments.anyFile();
        assertThatThrownBy(() -> starter.complete(job, late)).isInstanceOf(DataIntegrityViolationException.class);
        StoredDocument next =
                TestDocuments.stored(starter, documents, DocumentType.INVOICE, patient, TestDocuments.anyFile());

        // Once the second document's fact is there, everything before it is as well
        assertThat(publishedAbout(DocumentFacts.TOPIC, next.getId(), 1)).hasSize(1);
        List<JsonNode> published = publishedAbout(DocumentFacts.TOPIC, document.getId(), 1);
        assertThat(published).hasSize(1);
        assertThat(((ObjectNode) published.getFirst()).without(NEW_IN_EVERY_RUN))
                .isEqualTo(((ObjectNode) example).without(NEW_IN_EVERY_RUN));
        assertThat(published.toString()).doesNotContain(file.key(), file.sha256(), ".pdf");
    }
}

package com.yahyaelomari.healthpack.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.ai.domain.Question;
import com.yahyaelomari.healthpack.ai.exception.UnavailableException;
import com.yahyaelomari.healthpack.ai.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.ai.support.OtherServices;
import com.yahyaelomari.healthpack.ai.support.Stored;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

/** A clinic that has no keys yet, or a developer who doesn't need the assistant. */
@SpringBootTest(properties = {"healthpack.ai.claude.api-key=", "healthpack.ai.voyage.api-key="})
@AutoConfigureMockMvc
class WithoutKeysTest extends AbstractIntegrationTest {

    @Autowired
    private Assistant assistant;

    @Autowired
    private DocumentIndex index;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbc;

    private final UUID patient = OtherServices.patientWhoAllowsIt();

    @Test
    void theServiceIsHealthy() throws Exception {
        mockMvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
    }

    @Test
    void aQuestionIsNotAnsweredAndNotCounted() {
        Question question = new Question(UUID.randomUUID(), patient, "How was my potassium?", List.of());

        assertThatThrownBy(() -> assistant.ask(question, _ -> {}))
                .isInstanceOf(UnavailableException.class)
                .hasMessage("ANTHROPIC_API_KEY or VOYAGE_API_KEY is not set, so no question is answered");

        assertThat(CLAUDE.requests()).isEmpty();
        assertThat(new Stored(jdbc).questionsOf(patient)).isZero();
        assertThat(new Stored(jdbc).countedQuestionsOf(patient)).isZero();
    }

    /** Kafka keeps the fact, so the document is read once there is a key. */
    @Test
    void aDocumentIsNotDone() {
        UUID document = OtherServices.document(patient, "Potassium was normal.");

        assertThatThrownBy(() -> index.read(patient, document))
                .isInstanceOf(UnavailableException.class)
                .hasMessage("VOYAGE_API_KEY is not set");
    }
}

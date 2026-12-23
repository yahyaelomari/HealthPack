package com.yahyaelomari.healthpack.document.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DocumentJobTest {

    private final DocumentJob job = DocumentJob.builder()
            .idempotencyKey("appointment-confirmation:1:0")
            .type(DocumentType.APPOINTMENT_CONFIRMATION)
            .patientId(UUID.randomUUID())
            .content(Map.of("practitioner", "Dr. Jamie Doe"))
            .build();

    @Test
    void aJobThatFailedCanStillBeCompleted() {
        job.tryFailed();
        job.giveUp();
        assertThat(job.getStatus()).isEqualTo(JobStatus.FAILED);

        job.complete();

        assertThat(job.isComplete()).isTrue();
        assertThat(job.getAttempts()).isEqualTo(2);
    }

    @Test
    void aCompleteJobStaysComplete() {
        job.complete();

        assertThatThrownBy(job::complete).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(job::tryFailed).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(job::giveUp).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void theContentStaysOutOfTheLog() {
        assertThat(job).asString().doesNotContain("Doe");
    }
}

package com.yahyaelomari.healthpack.ai.repository;

import com.yahyaelomari.healthpack.ai.domain.RagQuery;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

/** Only for reading. QuestionLog writes. */
public interface RagQueryRepository extends Repository<RagQuery, UUID> {

    Page<RagQuery> findByPatientIdAndAnswerIsNotNull(UUID patientId, Pageable pageable);
}

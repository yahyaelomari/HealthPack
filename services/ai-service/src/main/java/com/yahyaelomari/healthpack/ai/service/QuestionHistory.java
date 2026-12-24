package com.yahyaelomari.healthpack.ai.service;

import com.yahyaelomari.healthpack.ai.api.dto.QuestionResponse;
import com.yahyaelomari.healthpack.ai.mapper.QuestionMapper;
import com.yahyaelomari.healthpack.ai.repository.RagQueryRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What a patient asked the assistant in the last weeks. */
@Service
@RequiredArgsConstructor
public class QuestionHistory {

    private final RagQueryRepository questions;
    private final QuestionMapper mapper;

    /** Only questions with an answer. */
    @Transactional(readOnly = true)
    public Page<QuestionResponse> of(UUID patientId, Pageable pageable) {
        return questions.findByPatientIdAndAnswerIsNotNull(patientId, pageable).map(mapper::toResponse);
    }
}

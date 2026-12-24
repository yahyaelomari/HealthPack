package com.yahyaelomari.healthpack.ai.mapper;

import com.yahyaelomari.healthpack.ai.api.dto.QuestionResponse;
import com.yahyaelomari.healthpack.ai.domain.RagQuery;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface QuestionMapper {

    QuestionResponse toResponse(RagQuery query);
}

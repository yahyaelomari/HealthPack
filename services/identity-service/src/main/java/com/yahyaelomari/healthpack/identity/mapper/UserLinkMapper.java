package com.yahyaelomari.healthpack.identity.mapper;

import com.yahyaelomari.healthpack.identity.api.dto.UserLinkResponse;
import com.yahyaelomari.healthpack.identity.domain.UserLink;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface UserLinkMapper {

    UserLinkResponse toResponse(UserLink link);
}

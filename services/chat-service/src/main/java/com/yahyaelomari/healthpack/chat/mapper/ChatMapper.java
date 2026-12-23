package com.yahyaelomari.healthpack.chat.mapper;

import com.yahyaelomari.healthpack.chat.api.dto.MessageResponse;
import com.yahyaelomari.healthpack.chat.api.dto.RoomResponse;
import com.yahyaelomari.healthpack.chat.domain.ChatMessage;
import com.yahyaelomari.healthpack.chat.domain.ChatRoom;
import org.mapstruct.Mapper;
import org.mapstruct.NullValueMappingStrategy;

@Mapper(componentModel = "spring", nullValueIterableMappingStrategy = NullValueMappingStrategy.RETURN_DEFAULT)
public interface ChatMapper {

    RoomResponse toResponse(ChatRoom room, long unread, Boolean online, boolean answering);

    MessageResponse toResponse(ChatMessage message, boolean read);
}

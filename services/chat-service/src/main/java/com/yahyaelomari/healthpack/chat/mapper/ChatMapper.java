package com.yahyaelomari.healthpack.chat.mapper;

import com.yahyaelomari.healthpack.chat.api.dto.MessageResponse;
import com.yahyaelomari.healthpack.chat.api.dto.RoomResponse;
import com.yahyaelomari.healthpack.chat.domain.ChatMessage;
import com.yahyaelomari.healthpack.chat.domain.ChatRoom;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ChatMapper {

    RoomResponse toResponse(ChatRoom room, long unread, Boolean online, boolean answering);

    MessageResponse toResponse(ChatMessage message, boolean read);
}

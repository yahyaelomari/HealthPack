package com.yahyaelomari.healthpack.chat.service;

import com.yahyaelomari.healthpack.chat.api.dto.RoomResponse;

/** @param isNew false when the two already had a room */
public record OpenedRoom(RoomResponse room, boolean isNew) {}

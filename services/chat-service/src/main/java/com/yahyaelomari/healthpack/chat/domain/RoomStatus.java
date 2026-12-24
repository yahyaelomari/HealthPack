package com.yahyaelomari.healthpack.chat.domain;

public enum RoomStatus {
    OPEN,

    /** Can still be read, but takes no more messages until the practitioner opens it again. */
    CLOSED
}

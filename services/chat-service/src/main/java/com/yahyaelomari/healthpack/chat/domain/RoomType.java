package com.yahyaelomari.healthpack.chat.domain;

/** Who a patient writes with. */
public enum RoomType {

    /** A practitioner who treats them. */
    CARE,

    /** The AI assistant, which answers from the patient's own documents. */
    ASSISTANT
}

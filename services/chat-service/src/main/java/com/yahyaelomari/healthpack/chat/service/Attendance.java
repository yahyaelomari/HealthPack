package com.yahyaelomari.healthpack.chat.service;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.domain.ChatRoom;
import com.yahyaelomari.healthpack.chat.domain.RoomStatus;
import com.yahyaelomari.healthpack.chat.domain.RoomType;
import com.yahyaelomari.healthpack.chat.domain.Side;
import com.yahyaelomari.healthpack.chat.live.LiveFrames;
import com.yahyaelomari.healthpack.chat.live.Presence;
import com.yahyaelomari.healthpack.chat.repository.ChatRoomRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.NestedRuntimeException;
import org.springframework.stereotype.Component;

/**
 * Tells the people somebody writes with when that person comes or leaves. It goes to the 100 rooms where something
 * happened last: for a practitioner with a thousand rooms, nobody is looking at the others.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class Attendance {

    private final Presence presence;
    private final ChatRoomRepository rooms;
    private final LiveFrames live;

    /** The connection just gave a sign of life. */
    public void seen(Caller caller, String connection) {
        for (UUID person : caller.records()) {
            if (presence.seen(person, connection)) {
                tell(caller, person, true);
            }
        }
    }

    /** The connection has ended. */
    public void gone(Caller caller, String connection) {
        for (UUID person : caller.records()) {
            if (presence.gone(person, connection)) {
                tell(caller, person, false);
            }
        }
    }

    private void tell(Caller caller, UUID person, boolean online) {
        try {
            if (person.equals(caller.patientId())) {
                rooms.findTop100ByPatientIdAndTypeAndStatusOrderByLastActivityAtDesc(
                                person, RoomType.CARE, RoomStatus.OPEN)
                        .forEach(room -> tell(room, Side.PATIENT, online));
            } else {
                rooms.findTop100ByPractitionerIdAndStatusOrderByLastActivityAtDesc(person, RoomStatus.OPEN)
                        .forEach(room -> tell(room, Side.PRACTITIONER, online));
            }
        } catch (NestedRuntimeException e) {
            // Not a reason to end somebody's connection
            log.warn("Nobody was told who is connected: {}", e.getClass().getSimpleName());
        }
    }

    private void tell(ChatRoom room, Side who, boolean online) {
        live.presence(room.getId(), who, online);
    }
}

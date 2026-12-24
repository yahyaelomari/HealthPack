package com.yahyaelomari.healthpack.chat.service;

import com.yahyaelomari.healthpack.chat.api.dto.OpenRoomRequest;
import com.yahyaelomari.healthpack.chat.api.dto.RoomResponse;
import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.domain.ChatRoom;
import com.yahyaelomari.healthpack.chat.domain.RoomStatus;
import com.yahyaelomari.healthpack.chat.domain.RoomType;
import com.yahyaelomari.healthpack.chat.domain.Side;
import com.yahyaelomari.healthpack.chat.event.ChatRoomFacts;
import com.yahyaelomari.healthpack.chat.exception.NeverMetException;
import com.yahyaelomari.healthpack.chat.exception.RoomNotFoundException;
import com.yahyaelomari.healthpack.chat.grpc.AppointmentClient;
import com.yahyaelomari.healthpack.chat.grpc.PatientClient;
import com.yahyaelomari.healthpack.chat.live.Presence;
import com.yahyaelomari.healthpack.chat.mapper.ChatMapper;
import com.yahyaelomari.healthpack.chat.repository.ChatMessageRepository;
import com.yahyaelomari.healthpack.chat.repository.ChatRoomRepository;
import com.yahyaelomari.healthpack.chat.repository.UnreadCount;
import com.yahyaelomari.healthpack.common.error.ImpossibleValueException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

/**
 * The rooms of whoever asks. Nothing here has a transaction around it, because Redis and the other services must not
 * hold a database connection. Only the changes have one.
 */
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@RequiredArgsConstructor
public class RoomService {

    private static final Set<String> ONE_ROOM_ONLY = Set.of("uq_chat_room_care", "uq_chat_room_assistant");

    private final ChatRoomRepository rooms;
    private final ChatMessageRepository messages;
    private final ChatMapper mapper;
    private final PatientClient patients;
    private final AppointmentClient appointments;
    private final ChatRoomFacts facts;
    private final Presence presence;
    private final TransactionOperations transaction;
    private final Clock clock;

    /** The room the caller has with that person, or a new one. */
    public OpenedRoom open(Caller caller, OpenRoomRequest request) {
        boolean withAssistant = Boolean.TRUE.equals(request.assistant());
        if (Stream.of(request.patientId(), request.practitionerId(), withAssistant ? "yes" : null)
                        .filter(Objects::nonNull)
                        .count()
                != 1) {
            throw new ImpossibleValueException("Send exactly one of patientId, practitionerId and assistant");
        }
        if (withAssistant) {
            UUID patient = caller.requirePatientId();
            return findOrCreate(
                    caller,
                    () -> rooms.findByPatientIdAndType(patient, RoomType.ASSISTANT),
                    () -> ChatRoom.withAssistant(patient, clock.instant()));
        }
        if (request.patientId() != null) {
            return openAsPractitioner(caller, request.patientId());
        }
        return openAsPatient(caller, request.practitionerId());
    }

    private OpenedRoom openAsPractitioner(Caller caller, UUID patient) {
        UUID practitioner = caller.requirePractitionerId();
        OpenedRoom opened =
                findOrCreate(caller, () -> rooms.findByPatientIdAndPractitionerId(patient, practitioner), () -> {
                    patients.requireActive(patient);
                    return ChatRoom.between(patient, practitioner, clock.instant());
                });
        if (opened.room().status() == RoomStatus.OPEN) {
            return opened;
        }
        // Whoever may close a room may open it again. A patient gets it as it is, closed
        transaction.executeWithoutResult(status -> {
            ChatRoom room = hold(opened.room().id());
            if (room.reopen()) {
                facts.opened(room);
            }
        });
        return new OpenedRoom(describe(caller, opened.room().id()), false);
    }

    private OpenedRoom openAsPatient(Caller caller, UUID practitioner) {
        UUID patient = caller.requirePatientId();
        return findOrCreate(caller, () -> rooms.findByPatientIdAndPractitionerId(patient, practitioner), () -> {
            if (!appointments.haveMet(patient, practitioner)) {
                throw new NeverMetException();
            }
            return ChatRoom.between(patient, practitioner, clock.instant());
        });
    }

    private OpenedRoom findOrCreate(Caller caller, Supplier<Optional<ChatRoom>> find, Supplier<ChatRoom> create) {
        Optional<ChatRoom> existing = find.get();
        if (existing.isPresent()) {
            return new OpenedRoom(describe(caller, List.of(existing.get())).getFirst(), false);
        }
        ChatRoom room = create.get();
        try {
            transaction.executeWithoutResult(status -> facts.opened(rooms.saveAndFlush(room)));
        } catch (DataIntegrityViolationException e) {
            if (e.getCause() instanceof ConstraintViolationException violation
                    && ONE_ROOM_ONLY.contains(violation.getConstraintName())) {
                // The other side opened it at the same moment
                return new OpenedRoom(
                        describe(caller, List.of(find.get().orElseThrow())).getFirst(), false);
            }
            throw e;
        }
        return new OpenedRoom(describe(caller, List.of(room)).getFirst(), true);
    }

    /** The last message first. */
    public Page<RoomResponse> ofCaller(Caller caller, Pageable pageable) {
        Page<ChatRoom> found = rooms.findOf(caller.patientId(), caller.practitionerId(), pageable);
        Map<UUID, RoomResponse> described =
                describe(caller, found.getContent()).stream().collect(Collectors.toMap(RoomResponse::id, room -> room));
        return found.map(room -> described.get(room.getId()));
    }

    /** Nobody can write in it any more. The practitioner can open it again. */
    public RoomResponse close(Caller caller, UUID id) {
        if (rooms.findById(id).flatMap(caller::sideIn).orElse(null) != Side.PRACTITIONER) {
            throw new RoomNotFoundException(id);
        }
        transaction.executeWithoutResult(status -> {
            ChatRoom room = hold(id);
            room.close();
            facts.closed(room);
        });
        return describe(caller, id);
    }

    private ChatRoom hold(UUID id) {
        return rooms.findAndHoldById(id).orElseThrow(() -> new RoomNotFoundException(id));
    }

    private RoomResponse describe(Caller caller, UUID id) {
        return describe(caller, List.of(rooms.findById(id).orElseThrow(() -> new RoomNotFoundException(id))))
                .getFirst();
    }

    /** Asks for all rooms at once what isn't in them: how much is unread, and who is connected. */
    private List<RoomResponse> describe(Caller caller, List<ChatRoom> found) {
        Map<UUID, Long> unread = messages
                .countUnread(found.stream().map(ChatRoom::getId).toList(), caller.patientId(), caller.practitionerId())
                .stream()
                .collect(Collectors.toMap(UnreadCount::roomId, UnreadCount::messages));
        Map<UUID, Boolean> online = presence.of(found.stream()
                .filter(room -> room.getType() == RoomType.CARE)
                .map(room -> otherPerson(caller, room))
                .collect(Collectors.toSet()));
        Instant now = clock.instant();
        return found.stream()
                .map(room -> mapper.toResponse(
                        room,
                        unread.getOrDefault(room.getId(), 0L),
                        room.getType() == RoomType.CARE ? online.get(otherPerson(caller, room)) : null,
                        room.isAnswering(now)))
                .toList();
    }

    private static UUID otherPerson(Caller caller, ChatRoom room) {
        return room.getPatientId().equals(caller.patientId()) ? room.getPractitionerId() : room.getPatientId();
    }
}

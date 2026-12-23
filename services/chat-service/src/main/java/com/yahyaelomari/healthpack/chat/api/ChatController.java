package com.yahyaelomari.healthpack.chat.api;

import com.yahyaelomari.healthpack.chat.api.dto.HistoryResponse;
import com.yahyaelomari.healthpack.chat.api.dto.MessageResponse;
import com.yahyaelomari.healthpack.chat.api.dto.OpenRoomRequest;
import com.yahyaelomari.healthpack.chat.api.dto.ReadRequest;
import com.yahyaelomari.healthpack.chat.api.dto.RoomResponse;
import com.yahyaelomari.healthpack.chat.api.dto.SendMessageRequest;
import com.yahyaelomari.healthpack.chat.api.dto.TicketResponse;
import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.grpc.CallerLookup;
import com.yahyaelomari.healthpack.chat.live.Tickets;
import com.yahyaelomari.healthpack.chat.service.MessageService;
import com.yahyaelomari.healthpack.chat.service.OpenedRoom;
import com.yahyaelomari.healthpack.chat.service.RoomService;
import com.yahyaelomari.healthpack.chat.service.SentMessage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Everything about chat that isn't live. Each method first asks who the caller is, and finds only their rooms. */
@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
public class ChatController {

    private static final int LAST_PAGE = 1_000_000;

    private final CallerLookup callers;
    private final RoomService rooms;
    private final MessageService messages;
    private final Tickets tickets;

    /** The room with that person: 201 when it is new, 200 when it was there. */
    @PostMapping("/rooms")
    public ResponseEntity<RoomResponse> open(@RequestBody OpenRoomRequest request) {
        OpenedRoom opened = rooms.open(callers.current(), request);
        return ResponseEntity.status(opened.isNew() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(opened.room());
    }

    /** The room with the last message comes first. */
    @GetMapping("/rooms")
    public Page<RoomResponse> mine(
            @RequestParam(defaultValue = "0") @Min(0) @Max(LAST_PAGE) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return rooms.ofCaller(callers.current(), PageRequest.of(page, size));
    }

    @PostMapping("/rooms/{id}/close")
    public RoomResponse close(@PathVariable UUID id) {
        return rooms.close(callers.current(), id);
    }

    /**
     * The newest message first.
     *
     * @param before the ID of the oldest message the app already has, to get the ones before it. Not a page number,
     *     because new messages would move everything while somebody scrolls
     */
    @GetMapping("/rooms/{id}/messages")
    public HistoryResponse history(
            @PathVariable UUID id,
            @RequestParam(required = false) UUID before,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return messages.history(callers.current(), id, before, size);
    }

    /** For an app without a live connection. 201 when the message is new, 200 when it was sent before. */
    @PostMapping("/rooms/{id}/messages")
    public ResponseEntity<MessageResponse> send(@PathVariable UUID id, @Valid @RequestBody SendMessageRequest request) {
        SentMessage sent = messages.send(callers.current(), id, request);
        return ResponseEntity.status(sent.isNew() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(sent.message());
    }

    @PostMapping("/rooms/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@PathVariable UUID id, @Valid @RequestBody ReadRequest request) {
        messages.read(callers.current(), id, request.messageId());
    }

    /** Opens one live connection within 30 seconds, at {@code /ws/chat?ticket=...}. */
    @PostMapping("/tickets")
    @ResponseStatus(HttpStatus.CREATED)
    public TicketResponse ticket() {
        Caller caller = callers.current();
        caller.requireAnyRecord();
        return tickets.issue(caller);
    }
}

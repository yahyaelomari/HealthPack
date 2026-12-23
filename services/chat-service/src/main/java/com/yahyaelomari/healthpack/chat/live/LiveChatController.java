package com.yahyaelomari.healthpack.chat.live;

import com.yahyaelomari.healthpack.chat.api.dto.ReadRequest;
import com.yahyaelomari.healthpack.chat.api.dto.SendMessageRequest;
import com.yahyaelomari.healthpack.chat.service.MessageService;
import com.yahyaelomari.healthpack.common.error.ProblemException;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.Message;
import org.springframework.messaging.converter.MessageConversionException;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.handler.annotation.support.MethodArgumentNotValidException;
import org.springframework.messaging.handler.annotation.support.MethodArgumentTypeMismatchException;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * What people send over a live connection. Whatever goes wrong comes back to that connection as an {@link ErrorFrame},
 * and never ends it.
 */
@Slf4j
@Controller
@RequiredArgsConstructor
public class LiveChatController {

    private final MessageService messages;
    private final LiveFrames live;
    private final JsonMapper json;

    /** Everybody in the room gets the message, its sender too: that is how they know it was saved. */
    @MessageMapping("/rooms.{roomId}.message")
    public void send(@DestinationVariable UUID roomId, @Valid @Payload SendMessageRequest request, Principal login) {
        messages.send(LiveLogin.callerOf(login), roomId, request);
    }

    @MessageMapping("/rooms.{roomId}.typing")
    public void typing(@DestinationVariable UUID roomId, Principal login) {
        messages.typing(LiveLogin.callerOf(login), roomId);
    }

    @MessageMapping("/rooms.{roomId}.read")
    public void read(@DestinationVariable UUID roomId, @Valid @Payload ReadRequest request, Principal login) {
        messages.read(LiveLogin.callerOf(login), roomId, request.messageId());
    }

    @MessageExceptionHandler
    void refused(ProblemException problem, Message<byte[]> frame) {
        answer(frame, HttpStatus.valueOf(problem.getStatusCode().value()), problem.getMessage());
    }

    @MessageExceptionHandler
    void invalid(MethodArgumentNotValidException problem, Message<byte[]> frame) {
        BindingResult result = problem.getBindingResult();
        answer(
                frame,
                HttpStatus.BAD_REQUEST,
                result == null
                        ? "The frame has no content"
                        : result.getFieldErrors().stream()
                                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                                .sorted()
                                .collect(Collectors.joining(", ")));
    }

    @MessageExceptionHandler({MessageConversionException.class, MethodArgumentTypeMismatchException.class})
    void unreadable(Message<byte[]> frame) {
        answer(frame, HttpStatus.BAD_REQUEST, "The frame can't be read");
    }

    @MessageExceptionHandler
    void broken(Exception problem, Message<byte[]> frame) {
        // Not its text, which can quote the message
        log.error("A frame could not be handled: {}", problem.getClass().getSimpleName());
        answer(frame, HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong on our side");
    }

    private void answer(Message<byte[]> frame, HttpStatus status, String detail) {
        live.error(
                SimpMessageHeaderAccessor.getSessionId(frame.getHeaders()),
                new ErrorFrame(
                        status.value(),
                        detail,
                        SimpMessageHeaderAccessor.getDestination(frame.getHeaders()),
                        clientIdIn(frame.getPayload())));
    }

    /** So the app knows which of its messages it is about. */
    private UUID clientIdIn(byte[] payload) {
        try {
            Reference reference = json.readValue(payload, Reference.class);
            return reference == null ? null : reference.clientId();
        } catch (JacksonException _) {
            return null;
        }
    }

    private record Reference(UUID clientId) {}
}

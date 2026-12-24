package com.yahyaelomari.healthpack.chat.live;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.repository.ChatRoomRepository;
import java.security.Principal;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.PathContainer;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.core.Authentication;
import org.springframework.security.messaging.access.intercept.MessageAuthorizationContext;
import org.springframework.security.messaging.access.intercept.MessageMatcherDelegatingAuthorizationManager;
import org.springframework.security.messaging.util.matcher.PathPatternMessageMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * What a connection may do. Every frame that comes in passes here, and what no rule names is refused. That matters most
 * for a SEND straight to a room's topic: RabbitMQ would pass it on, and nobody could tell it from a real message.
 */
@Component
public class FrameRules implements ChannelInterceptor {

    /** What a subscription may say. RabbitMQ knows more headers: with "x-queue-name" one could read any of its queues. */
    private static final Set<String> KNOWN_HEADERS = Set.of(
            StompHeaderAccessor.STOMP_ID_HEADER,
            StompHeaderAccessor.STOMP_DESTINATION_HEADER,
            StompHeaderAccessor.STOMP_RECEIPT_HEADER);

    /** On one connection. The web app needs three, and each one is a queue in RabbitMQ. */
    private static final int MOST_SUBSCRIPTIONS = 20;

    private static final String MY_ERRORS = "/user/queue/errors";
    private static final String MY_ALERTS = "/user/queue/alerts";

    private final ChatRoomRepository rooms;
    private final LiveFrames live;
    private final AuthorizationManager<Message<?>> rules;

    public FrameRules(ChatRoomRepository rooms, LiveFrames live) {
        this.rooms = rooms;
        this.live = live;
        this.rules = rules();
    }

    private AuthorizationManager<Message<?>> rules() {
        PathPatternParser parser = new PathPatternParser();
        // A destination is a name and not a URL: in a URL, "rooms.1;x" and "rooms.%31" would count as "rooms.1"
        parser.setPathOptions(PathContainer.Options.MESSAGE_ROUTE);
        PathPatternMessageMatcher.Builder to = PathPatternMessageMatcher.withPathPatternParser(parser);
        return MessageMatcherDelegatingAuthorizationManager.builder()
                .simpTypeMatchers(
                        SimpMessageType.CONNECT,
                        SimpMessageType.HEARTBEAT,
                        SimpMessageType.UNSUBSCRIBE,
                        SimpMessageType.DISCONNECT)
                .permitAll()
                .matchers(
                        to.matcher(SimpMessageType.MESSAGE, "/app/rooms.{roomId}.message"),
                        to.matcher(SimpMessageType.MESSAGE, "/app/rooms.{roomId}.typing"),
                        to.matcher(SimpMessageType.MESSAGE, "/app/rooms.{roomId}.read"))
                .authenticated() // MessageService looks whose room it is
                .matchers(to.matcher(SimpMessageType.SUBSCRIBE, LiveFrames.ROOM + "{roomId}"))
                .access(this::isInRoom)
                .matchers(to.matcher(SimpMessageType.SUBSCRIBE, MY_ERRORS))
                .authenticated()
                .matchers(to.matcher(SimpMessageType.SUBSCRIBE, MY_ALERTS))
                .access(FrameRules::isPractitioner)
                .anyMessage()
                .denyAll()
                .build();
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor frame = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (frame == null || !isAllowed(frame.getUser(), message)) {
            if (frame != null) {
                refuse(frame, HttpStatus.FORBIDDEN, "This isn't allowed here");
            }
            return null; // which drops it
        }
        if (frame.getCommand() == StompCommand.SUBSCRIBE || frame.getCommand() == StompCommand.UNSUBSCRIBE) {
            List.copyOf(frame.toNativeHeaderMap().keySet()).stream()
                    .filter(header -> !KNOWN_HEADERS.contains(header))
                    .forEach(frame::removeNativeHeader);
        }
        if (frame.getCommand() == StompCommand.SUBSCRIBE) {
            if (!takesPlace(frame)) {
                refuse(
                        frame,
                        HttpStatus.TOO_MANY_REQUESTS,
                        "A connection has at most " + MOST_SUBSCRIPTIONS + " subscriptions, each with an id");
                return null;
            }
            useOwnTopic(frame);
        } else if (frame.getCommand() == StompCommand.UNSUBSCRIBE && frame.getSubscriptionId() != null) {
            Subscriptions.of(frame).ids().remove(frame.getSubscriptionId());
        }
        return message;
    }

    private void refuse(StompHeaderAccessor frame, HttpStatus status, String detail) {
        live.error(frame.getSessionId(), new ErrorFrame(status.value(), detail, frame.getDestination(), null));
    }

    /** The frames of a connection come here one after another, so nothing changes between the look and the add. */
    private static boolean takesPlace(StompHeaderAccessor subscription) {
        String id = subscription.getSubscriptionId();
        if (id == null) {
            return false; // nobody could count it
        }
        Set<String> taken = Subscriptions.of(subscription).ids();
        return taken.contains(id) || (taken.size() < MOST_SUBSCRIPTIONS && taken.add(id));
    }

    private boolean isAllowed(Principal user, Message<?> message) {
        AuthorizationResult result = rules.authorize(() -> (Authentication) user, message);
        return result != null && result.isGranted();
    }

    /** Everyone subscribes to the same two names, and each gets a topic of their own that they can't name themselves. */
    private static void useOwnTopic(StompHeaderAccessor frame) {
        if (MY_ERRORS.equals(frame.getDestination())) {
            frame.setDestination(LiveFrames.errorsOf(frame.getSessionId()));
        } else if (MY_ALERTS.equals(frame.getDestination())) {
            frame.setDestination(LiveFrames.alertsOf(callerOf(frame).practitionerId()));
        }
    }

    private AuthorizationDecision isInRoom(
            Supplier<? extends Authentication> login, MessageAuthorizationContext<?> frame) {
        String name = frame.getVariables().get("roomId");
        return new AuthorizationDecision(idIn(name) != null
                && rooms.findById(idIn(name))
                        .flatMap(LiveLogin.callerOf(login.get())::sideIn)
                        .isPresent());
    }

    private static AuthorizationDecision isPractitioner(
            Supplier<? extends Authentication> login, MessageAuthorizationContext<?> frame) {
        return new AuthorizationDecision(LiveLogin.callerOf(login.get()).practitionerId() != null);
    }

    /** Only an ID as we write it. Java also reads "1-1-1-1-1", and RabbitMQ reads "*" and "#" as "every room". */
    private static UUID idIn(String name) {
        try {
            UUID id = UUID.fromString(name);
            return id.toString().equals(name) ? id : null;
        } catch (IllegalArgumentException _) {
            return null;
        }
    }

    private static Caller callerOf(StompHeaderAccessor frame) {
        return LiveLogin.callerOf(frame.getUser());
    }

    /** What a connection listens to. It is kept with the connection, so it is gone together with it. */
    private record Subscriptions(Set<String> ids) {

        private static Subscriptions of(StompHeaderAccessor frame) {
            return (Subscriptions) Objects.requireNonNull(frame.getSessionAttributes())
                    .computeIfAbsent("subscriptions", _ -> new Subscriptions(ConcurrentHashMap.newKeySet()));
        }
    }
}

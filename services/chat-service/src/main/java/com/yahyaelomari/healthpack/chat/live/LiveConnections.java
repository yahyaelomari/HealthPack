package com.yahyaelomari.healthpack.chat.live;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.service.Attendance;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.Future;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.handler.WebSocketHandlerDecoratorFactory;

/**
 * What an open connection means, whatever is said over it: its owner is there, and it ends after half an hour. Whatever
 * arrives is a sign of life, above all the heartbeat that the web app sends every 10 seconds.
 */
@Slf4j
@Component
public class LiveConnections implements WebSocketHandlerDecoratorFactory {

    /** 4000 and up are for applications. The web app gets a new ticket and connects again. */
    static final CloseStatus TIME_IS_UP = new CloseStatus(4000, "Time is up, connect again");

    private static final String END = "end";

    private final Attendance attendance;
    private final TaskScheduler scheduler;
    private final Clock clock;
    private final Duration longest;

    /** @param scheduler needs the WebSocket configuration, which needs this one */
    public LiveConnections(
            Attendance attendance,
            @Lazy @Qualifier("messageBrokerTaskScheduler") TaskScheduler scheduler,
            Clock clock,
            @Value("${healthpack.chat.longest-connection}") Duration longest) {
        this.attendance = attendance;
        this.scheduler = scheduler;
        this.clock = clock;
        this.longest = longest;
    }

    @Override
    public WebSocketHandler decorate(WebSocketHandler handler) {
        return new Connection(handler);
    }

    private final class Connection extends WebSocketHandlerDecorator {

        private Connection(WebSocketHandler handler) {
            super(handler);
        }

        @Override
        public void afterConnectionEstablished(WebSocketSession session) throws Exception {
            session.getAttributes()
                    .put(
                            END,
                            scheduler.schedule(
                                    () -> end(session), clock.instant().plus(longest)));
            super.afterConnectionEstablished(session);
        }

        @Override
        public void handleMessage(WebSocketSession session, WebSocketMessage<?> message) throws Exception {
            super.handleMessage(session, message);
            attendance.seen(owner(session), session.getId());
        }

        @Override
        public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
            if (session.getAttributes().get(END) instanceof Future<?> end) {
                end.cancel(false);
            }
            try {
                super.afterConnectionClosed(session, status);
            } finally {
                attendance.gone(owner(session), session.getId());
            }
        }

        private static Caller owner(WebSocketSession session) {
            return LiveLogin.callerOf(session.getPrincipal());
        }

        private static void end(WebSocketSession session) {
            try {
                session.close(TIME_IS_UP);
            } catch (IOException e) {
                log.debug("Connection {} was closed already", session.getId(), e);
            }
        }
    }
}

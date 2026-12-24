package com.yahyaelomari.healthpack.chat.live;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.service.Attendance;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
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
 * What an open connection means, whatever is said over it: its owner is there, it ends after half an hour, and a login
 * has only a few of them. Whatever arrives is a sign of life, above all the heartbeat that the web app sends every 10
 * seconds.
 */
@Slf4j
@Component
public class LiveConnections implements WebSocketHandlerDecoratorFactory {

    /** 4000 and up are for applications. The web app gets a new ticket and connects again. */
    static final CloseStatus TIME_IS_UP = new CloseStatus(4000, "Time is up, connect again");

    /**
     * Its login has opened more connections than it may have. The web app must not connect again by itself: it would end
     * another tab, which would come back too, and so on for ever.
     */
    static final CloseStatus OPENED_ELSEWHERE = new CloseStatus(4001, "Opened in too many places");

    private static final String END = "end";

    private final Attendance attendance;
    private final TaskScheduler scheduler;
    private final Clock clock;
    private final Duration longest;
    private final int connectionsPerLogin;
    /** The oldest first. Only touched while holding its lock. */
    private final List<WebSocketSession> open = new ArrayList<>();

    /** @param scheduler needs the WebSocket configuration, which needs this one */
    public LiveConnections(
            Attendance attendance,
            @Lazy @Qualifier("messageBrokerTaskScheduler") TaskScheduler scheduler,
            Clock clock,
            @Value("${healthpack.chat.longest-connection}") Duration longest,
            @Value("${healthpack.chat.connections-per-login}") int connectionsPerLogin) {
        this.attendance = attendance;
        this.scheduler = scheduler;
        this.clock = clock;
        this.longest = longest;
        this.connectionsPerLogin = connectionsPerLogin;
    }

    @Override
    public WebSocketHandler decorate(WebSocketHandler handler) {
        return new Connection(handler);
    }

    private void enter(WebSocketSession session) {
        String login = owner(session).login();
        List<WebSocketSession> tooMany;
        synchronized (open) {
            open.removeIf(other -> !other.isOpen()); // one that was lost before it came to this list
            open.add(session);
            List<WebSocketSession> theirs = open.stream()
                    .filter(other -> owner(other).login().equals(login))
                    .toList();
            tooMany = theirs.subList(0, Math.max(0, theirs.size() - connectionsPerLogin));
        }
        tooMany.forEach(oldest -> end(oldest, OPENED_ELSEWHERE)); // without the lock, because each of them leaves now
    }

    private void leave(WebSocketSession session) {
        synchronized (open) {
            open.remove(session);
        }
    }

    private static Caller owner(WebSocketSession session) {
        return LiveLogin.callerOf(session.getPrincipal());
    }

    private static void end(WebSocketSession session, CloseStatus reason) {
        try {
            session.close(reason);
        } catch (IOException e) {
            log.debug("Connection {} was closed already", session.getId(), e);
        }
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
                                    () -> end(session, TIME_IS_UP),
                                    clock.instant().plus(longest)));
            super.afterConnectionEstablished(session);
            enter(session);
        }

        @Override
        public void handleMessage(WebSocketSession session, WebSocketMessage<?> message) throws Exception {
            super.handleMessage(session, message);
            attendance.seen(owner(session), session.getId());
        }

        @Override
        public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
            leave(session);
            if (session.getAttributes().get(END) instanceof Future<?> end) {
                end.cancel(false);
            }
            try {
                super.afterConnectionClosed(session, status);
            } finally {
                attendance.gone(owner(session), session.getId());
            }
        }
    }
}

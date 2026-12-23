package com.yahyaelomari.healthpack.chat.live;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.exception.TicketsUnavailableException;
import java.security.Principal;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.socket.server.support.DefaultHandshakeHandler;
import org.springframework.web.util.UriComponentsBuilder;

/** Lets a connection in when it comes from the web app and brings a ticket, and remembers whose ticket it was. */
@Component
public class TicketHandshake extends DefaultHandshakeHandler implements HandshakeInterceptor {

    private static final String LOGIN = "login";

    private final Tickets tickets;
    private final Set<String> allowedOrigins;

    public TicketHandshake(Tickets tickets, @Value("${healthpack.chat.allowed-origins}") Set<String> allowedOrigins) {
        this.tickets = tickets;
        this.allowedOrigins = Set.copyOf(allowedOrigins);
    }

    @Override
    public boolean beforeHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler handler,
            Map<String, Object> attributes) {
        // Every browser says which page it is. Spring looks too, but later, and fails on one that isn't a URL
        String origin = request.getHeaders().getOrigin();
        if (origin != null && !allowedOrigins.contains(origin)) {
            response.setStatusCode(HttpStatus.FORBIDDEN);
            return false;
        }
        String ticket = UriComponentsBuilder.fromUri(request.getURI())
                .build()
                .getQueryParams()
                .getFirst("ticket");
        try {
            Optional<Caller> caller = ticket == null ? Optional.empty() : tickets.take(ticket);
            caller.ifPresentOrElse(
                    known -> attributes.put(LOGIN, LiveLogin.of(known)),
                    () -> response.setStatusCode(HttpStatus.UNAUTHORIZED));
            return caller.isPresent();
        } catch (TicketsUnavailableException e) {
            response.setStatusCode(e.getStatusCode());
            return false;
        }
    }

    @Override
    public void afterHandshake(
            ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler, Exception problem) {
        // Nothing to clean up: the ticket is gone already
    }

    @Override
    protected Principal determineUser(
            ServerHttpRequest request, WebSocketHandler handler, Map<String, Object> attributes) {
        return (Principal) attributes.get(LOGIN);
    }
}

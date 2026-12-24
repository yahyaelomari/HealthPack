package com.yahyaelomari.healthpack.chat.live;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import java.security.Principal;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Whose connection it is. The same kind of login as in a REST request, because the outbox reads from it who did
 * something. It holds no real token: the ticket took the place of that.
 */
final class LiveLogin {

    private LiveLogin() {}

    static JwtAuthenticationToken of(Caller caller) {
        Jwt who = Jwt.withTokenValue("opened with a ticket")
                .header("typ", "ticket")
                .subject(caller.login())
                .build();
        JwtAuthenticationToken login = new JwtAuthenticationToken(who, List.of());
        login.setDetails(caller);
        return login;
    }

    static Caller callerOf(@Nullable Principal login) {
        if (login instanceof JwtAuthenticationToken ticket && ticket.getDetails() instanceof Caller caller) {
            return caller;
        }
        throw new IllegalStateException("This connection wasn't opened with a ticket");
    }
}

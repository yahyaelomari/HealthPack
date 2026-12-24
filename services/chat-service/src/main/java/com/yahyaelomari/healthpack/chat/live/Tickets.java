package com.yahyaelomari.healthpack.chat.live;

import com.yahyaelomari.healthpack.chat.api.dto.TicketResponse;
import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.exception.TicketsUnavailableException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Opens one WebSocket within 30 seconds, for whoever asked for it with their token. docs/adr/0015-chat-login-with-a-ticket.md
 * explains why the token itself doesn't.
 */
@Component
public class Tickets {

    private static final int RANDOM_BYTES = 32;

    private final SecureRandom random = new SecureRandom();
    private final StringRedisTemplate redis;
    private final JsonMapper json;
    private final Clock clock;
    private final Duration ttl;

    public Tickets(
            StringRedisTemplate redis,
            JsonMapper json,
            Clock clock,
            @Value("${healthpack.chat.ticket.ttl}") Duration ttl) {
        this.redis = redis;
        this.json = json;
        this.clock = clock;
        this.ttl = ttl;
    }

    public TicketResponse issue(Caller caller) {
        byte[] bytes = new byte[RANDOM_BYTES];
        random.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        TicketResponse issued = new TicketResponse(ticket, clock.instant().plus(ttl));
        try {
            redis.opsForValue().set(key(ticket), json.writeValueAsString(caller), ttl);
        } catch (DataAccessException e) {
            throw new TicketsUnavailableException(e);
        }
        return issued;
    }

    /** Takes a ticket. Read and deleted in one step, so of two who try at the same moment only one gets in. */
    public Optional<Caller> take(String ticket) {
        try {
            return Optional.ofNullable(redis.opsForValue().getAndDelete(key(ticket)))
                    .map(caller -> json.readValue(caller, Caller.class));
        } catch (DataAccessException e) {
            throw new TicketsUnavailableException(e);
        }
    }

    /** Only the hash is stored, so whoever can read Redis finds no ticket there. */
    private static String key(String ticket) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(ticket.getBytes(StandardCharsets.UTF_8));
            return "chat-ticket:" + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java has SHA-256", e);
        }
    }
}

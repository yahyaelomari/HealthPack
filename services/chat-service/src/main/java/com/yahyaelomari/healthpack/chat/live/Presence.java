package com.yahyaelomari.healthpack.chat.live;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Who is connected right now, to whichever copy of this service. Kept in Redis for 30 seconds after the last sign of
 * life, so nobody stays connected for ever after a crash. Each connection counts for itself: whoever closes one of two
 * tabs is still there.
 *
 * <p>When Redis is down nobody knows, and the chat goes on without it.
 */
@Slf4j
@Component
public class Presence {

    private static final RedisScript<Long> SEEN = RedisScript.of(new ClassPathResource("redis/seen.lua"), Long.class);
    private static final RedisScript<Long> GONE = RedisScript.of(new ClassPathResource("redis/gone.lua"), Long.class);
    private static final RedisScript<String> ONLINE =
            RedisScript.of(new ClassPathResource("redis/online.lua"), String.class);

    private final StringRedisTemplate redis;
    private final Duration ttl;

    public Presence(StringRedisTemplate redis, @Value("${healthpack.chat.presence.ttl}") Duration ttl) {
        this.redis = redis;
        this.ttl = ttl;
    }

    /** @return whether this person was away until now */
    public boolean seen(UUID person, String connection) {
        try {
            return redis.execute(SEEN, List.of(key(person)), connection, String.valueOf(ttl.toMillis())) == 1;
        } catch (DataAccessException e) {
            warn(e);
            return false;
        }
    }

    /** @return whether this person has no other connection */
    public boolean gone(UUID person, String connection) {
        try {
            return redis.execute(GONE, List.of(key(person)), connection) == 1;
        } catch (DataAccessException e) {
            warn(e);
            return false;
        }
    }

    /** @return whether each of them is connected, or nothing at all when Redis doesn't answer */
    public Map<UUID, Boolean> of(Collection<UUID> people) {
        if (people.isEmpty()) {
            return Map.of();
        }
        List<UUID> asked = new ArrayList<>(people);
        String answer;
        try {
            answer = redis.execute(ONLINE, asked.stream().map(Presence::key).toList());
        } catch (DataAccessException e) {
            warn(e);
            return Map.of();
        }
        Map<UUID, Boolean> online = new HashMap<>();
        for (int i = 0; i < asked.size(); i++) {
            online.put(asked.get(i), answer.charAt(i) == '1');
        }
        return online;
    }

    private static void warn(DataAccessException e) {
        log.warn(
                "Redis is not answering, so nobody knows who is connected: {}",
                e.getClass().getSimpleName());
    }

    private static String key(UUID person) {
        return "chat-presence:" + person;
    }
}

package com.yahyaelomari.healthpack.chat.live;

import java.time.Duration;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * How much one login may send in a minute, on all its connections and to all copies of this service together. When
 * Redis is down everything goes through, as docs/adr/0006-redis-failures.md explains.
 */
@Slf4j
@Component
public class SendingLimit {

    private static final RedisScript<Long> ALLOW =
            RedisScript.of(new ClassPathResource("redis/allow-message.lua"), Long.class);
    private static final Duration MINUTE = Duration.ofMinutes(1);

    /** The web app says it every few seconds while someone types. */
    private static final int TYPING_PER_MINUTE = 60;

    private final StringRedisTemplate redis;
    private final int messagesPerMinute;

    public SendingLimit(
            StringRedisTemplate redis, @Value("${healthpack.chat.messages-per-minute}") int messagesPerMinute) {
        this.redis = redis;
        this.messagesPerMinute = messagesPerMinute;
    }

    public boolean allowsMessage(String login) {
        return allows("chat-messages:" + login, messagesPerMinute);
    }

    public boolean allowsTyping(String login) {
        return allows("chat-typing:" + login, TYPING_PER_MINUTE);
    }

    private boolean allows(String key, int most) {
        try {
            return redis.execute(ALLOW, List.of(key), String.valueOf(most), String.valueOf(MINUTE.toMillis())) == 1;
        } catch (DataAccessException e) {
            log.warn(
                    "Redis is not answering, so nobody counts the messages: {}",
                    e.getClass().getSimpleName());
            return true;
        }
    }
}

package com.yahyaelomari.healthpack.scheduling.hold;

import com.yahyaelomari.healthpack.scheduling.domain.Slot;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Keeps a slot for someone for two minutes while they fill in the form, so they don't lose it at the
 * last step. The holds are in Redis: every copy of the service sees them and they run out by themselves.
 *
 * <p>A hold is a courtesy. What makes double-booking impossible is {@code no_double_booking} in the
 * database, so when Redis is down booking simply goes on without holds.
 */
@Slf4j
@Component
public class SlotHolds {

    private static final RedisScript<Long> HOLD =
            RedisScript.of(new ClassPathResource("redis/hold-slot.lua"), Long.class);
    private static final RedisScript<Long> RELEASE =
            RedisScript.of(new ClassPathResource("redis/release-slot.lua"), Long.class);

    private final StringRedisTemplate redis;
    private final Duration length;

    public SlotHolds(StringRedisTemplate redis, @Value("${healthpack.scheduling.slot-hold.ttl}") Duration length) {
        this.redis = redis;
        this.length = length;
    }

    /** How long the login may keep the slot, or empty when somebody else has it. */
    public Optional<Duration> hold(UUID practitionerId, Slot slot, String login) {
        try {
            Long left = redis.execute(
                    HOLD,
                    List.of(slotKey(practitionerId, slot), loginKey(login)),
                    login,
                    String.valueOf(length.toMillis()));
            return left > 0 ? Optional.of(Duration.ofMillis(left)) : Optional.empty();
        } catch (DataAccessException e) {
            warn(e);
            return Optional.of(length);
        }
    }

    public void release(UUID practitionerId, Slot slot, String login) {
        try {
            redis.execute(RELEASE, List.of(slotKey(practitionerId, slot), loginKey(login)), login);
        } catch (DataAccessException e) {
            warn(e); // it runs out by itself
        }
    }

    /** Those of the slots that somebody other than this login is holding. */
    public Set<Slot> heldByOthers(UUID practitionerId, List<Slot> slots, String login) {
        if (slots.isEmpty()) {
            return Set.of();
        }
        List<String> owners;
        try {
            owners = redis.opsForValue()
                    .multiGet(slots.stream()
                            .map(slot -> slotKey(practitionerId, slot))
                            .toList());
        } catch (DataAccessException e) {
            warn(e);
            return Set.of();
        }
        List<Slot> held = new ArrayList<>();
        for (int i = 0; i < slots.size(); i++) {
            String owner = owners.get(i);
            if (owner != null && !owner.equals(login)) {
                held.add(slots.get(i));
            }
        }
        return new HashSet<>(held);
    }

    private static void warn(DataAccessException e) {
        log.warn(
                "Redis is not answering, carrying on without slot holds: {}",
                e.getClass().getSimpleName());
    }

    // Two slots of one practitioner never start at the same moment, so the start is enough.
    private static String slotKey(UUID practitionerId, Slot slot) {
        return "slot-hold:" + practitionerId + ":" + slot.start().getEpochSecond();
    }

    private static String loginKey(String login) {
        return "slot-hold-of:" + login;
    }
}

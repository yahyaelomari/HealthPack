package com.yahyaelomari.healthpack.terminology.service;

import com.yahyaelomari.healthpack.terminology.config.CacheProperties;
import com.yahyaelomari.healthpack.terminology.domain.CodeRef;
import com.yahyaelomari.healthpack.terminology.domain.Concept;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The second level of the cache, in Redis: what one copy of the service looked up, the others don't have to. It only
 * saves work, so when Redis is down, the answer is "nothing here" and the database is asked.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SharedConcepts {

    private static final String PREFIX = "terminology:concept:";

    private final StringRedisTemplate redis;
    private final JsonMapper json;
    private final CacheProperties settings;

    public List<Concept> find(Collection<CodeRef> codes) {
        try {
            List<String> found = redis.opsForValue()
                    .multiGet(codes.stream().map(SharedConcepts::key).toList());
            return found == null
                    ? List.of()
                    : found.stream()
                            .filter(Objects::nonNull)
                            .map(value -> json.readValue(value, Concept.class))
                            .toList();
        } catch (DataAccessException | JacksonException e) {
            log.warn("The shared cache can't be read: {}", e.getClass().getSimpleName());
            return List.of();
        }
    }

    public void keep(Collection<Concept> concepts) {
        List<Concept> all = new ArrayList<>(concepts);
        try {
            redis.executePipelined((RedisCallback<Object>) connection -> {
                for (Concept concept : all) {
                    connection
                            .stringCommands()
                            .setEx(
                                    redis.getStringSerializer().serialize(key(concept.ref())),
                                    settings.sharedFor().toSeconds(),
                                    redis.getStringSerializer().serialize(json.writeValueAsString(concept)));
                }
                return null;
            });
        } catch (DataAccessException e) {
            log.warn("The shared cache can't be written: {}", e.getClass().getSimpleName());
        }
    }

    private static String key(CodeRef code) {
        return PREFIX + code.system() + ":" + code.code();
    }
}

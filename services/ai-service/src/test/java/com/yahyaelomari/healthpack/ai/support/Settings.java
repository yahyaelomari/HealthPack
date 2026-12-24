package com.yahyaelomari.healthpack.ai.support;

import com.yahyaelomari.healthpack.ai.config.AiProperties;
import java.time.Duration;
import java.time.ZoneId;

/** The settings of application.properties, for a test without Spring. */
public final class Settings {

    private Settings() {}

    /** @param key for both, may be empty */
    public static AiProperties with(String key, String claudeUrl, String voyageUrl) {
        return new AiProperties(
                new AiProperties.Claude(key, claudeUrl, "claude-opus-5-6", "medium", 16000),
                new AiProperties.Voyage(key, voyageUrl, "voyage-3.5"),
                new AiProperties.Search(8, 0.3),
                30,
                ZoneId.of("UTC"),
                Duration.ofSeconds(5),
                Duration.ofDays(30));
    }
}

package com.yahyaelomari.healthpack.terminology.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.yahyaelomari.healthpack.terminology.domain.CodeRef;
import com.yahyaelomari.healthpack.terminology.domain.Concept;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(CacheProperties.class)
public class CacheConfig {

    /** The first level of the cache, in this copy's own memory. Its hit rate is in the metrics. */
    @Bean
    Cache<CodeRef, Concept> localConcepts(CacheProperties settings, MeterRegistry metrics) {
        Cache<CodeRef, Concept> cache = Caffeine.newBuilder()
                .maximumSize(settings.localSize())
                .expireAfterWrite(settings.localFor())
                .recordStats()
                .build();
        return CaffeineCacheMetrics.monitor(metrics, cache, "concepts");
    }
}

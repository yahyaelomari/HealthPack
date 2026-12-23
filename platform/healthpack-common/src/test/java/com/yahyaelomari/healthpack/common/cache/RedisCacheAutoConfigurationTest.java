package com.yahyaelomari.healthpack.common.cache;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The caches here stand in for Redis: one that works, and one that is down. */
class RedisCacheAutoConfigurationTest {

    private final ApplicationContextRunner service = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RedisCacheAutoConfiguration.class))
            .withBean(Lookup.class);

    @Test
    void aServiceThatAsksForRedisCachingLooksThingsUpOnce() {
        service.withUserConfiguration(WorkingCache.class)
                .withPropertyValues("spring.cache.type=redis")
                .run(context -> {
                    Lookup lookup = context.getBean(Lookup.class);
                    assertThat(lookup.find("a")).isEqualTo("found a");
                    assertThat(lookup.find("a")).isEqualTo("found a");
                    assertThat(lookup.calls()).isEqualTo(1);
                });
    }

    @Test
    void aCacheThatIsDownDoesNotStopTheLookup() {
        service.withUserConfiguration(BrokenCache.class)
                .withPropertyValues("spring.cache.type=redis")
                .run(context -> {
                    Lookup lookup = context.getBean(Lookup.class);
                    assertThat(lookup.find("a")).isEqualTo("found a");
                    assertThat(lookup.find("a")).isEqualTo("found a");
                    assertThat(lookup.calls()).isEqualTo(2);
                });
    }

    @Test
    void aServiceThatDoesNotAskForItCachesNothing() {
        service.withUserConfiguration(WorkingCache.class)
                .run(context -> assertThat(context).doesNotHaveBean(RedisCacheAutoConfiguration.class));
    }

    static class Lookup {

        private final AtomicInteger calls = new AtomicInteger();

        @Cacheable("lookups")
        public String find(String id) {
            calls.incrementAndGet();
            return "found " + id;
        }

        public int calls() {
            return calls.get();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class WorkingCache {
        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class BrokenCache {
        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager() {
                @Override
                protected org.springframework.cache.Cache createConcurrentMapCache(String name) {
                    return new ConcurrentMapCache(name) {
                        @Override
                        protected Object lookup(Object key) {
                            throw new IllegalStateException("down");
                        }

                        @Override
                        public void put(Object key, Object value) {
                            throw new IllegalStateException("down");
                        }
                    };
                }
            };
        }
    }
}

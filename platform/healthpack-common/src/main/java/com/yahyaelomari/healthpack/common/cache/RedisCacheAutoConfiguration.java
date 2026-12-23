package com.yahyaelomari.healthpack.common.cache;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.LoggingCacheErrorHandler;

/** Turns on {@code @Cacheable} in a service that sets {@code spring.cache.type=redis}. */
@AutoConfiguration(before = CacheAutoConfiguration.class)
@ConditionalOnProperty(name = "spring.cache.type", havingValue = "redis")
@EnableCaching(proxyTargetClass = true)
public class RedisCacheAutoConfiguration implements CachingConfigurer {

    /** A cache only saves work. When Redis is down the failure is logged and the real method is called. */
    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }
}

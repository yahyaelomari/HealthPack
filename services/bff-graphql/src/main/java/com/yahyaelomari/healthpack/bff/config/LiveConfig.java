package com.yahyaelomari.healthpack.bff.config;

import com.yahyaelomari.healthpack.bff.live.LiveProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LiveProperties.class)
class LiveConfig {

    /**
     * Counts the time for all open pages. One thread is enough, because nothing that it starts ever waits. Reactor has
     * timers of its own, but those never stop, and Tomcat warns about each of them when the service does.
     */
    @Bean(destroyMethod = "dispose")
    Scheduler liveTimer() {
        return Schedulers.newSingle("live-timer", true);
    }
}

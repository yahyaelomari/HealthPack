package com.yahyaelomari.healthpack.bff.live;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param topics where the facts about records are
 * @param lookEvery how often it looks for new topics and partitions, and tries again while Kafka is away
 * @param timelineDelay how long clinical-service gets to write a laboratory report into the timeline
 * @param longest how long a page stays connected at most
 * @param pagesPerLogin how many pages of one login stay connected to one copy of this service
 * @param keepAlive how often something is sent when nothing changes
 */
@ConfigurationProperties("healthpack.live")
public record LiveProperties(
        List<String> topics,
        Duration lookEvery,
        Duration timelineDelay,
        Duration longest,
        int pagesPerLogin,
        Duration keepAlive) {}

package com.yahyaelomari.healthpack.common.outbox;

import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.MetadataRecoveryStrategy;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

/**
 * The topics a service publishes to. Left to Kafka itself, a topic would get one partition and lose its facts after a
 * week.
 *
 * <p>Facts are for everyone and are kept forever. A topic whose name starts with the name of the service, such as
 * {@code lab-service.critical-values}, is a step on the way inside that service, and is emptied after a week.
 */
@Slf4j
public class EventTopics {

    /** Facts about one record share a partition. The number can't change later without mixing up their order. */
    private static final int PARTITIONS = 6;

    private static final int REQUEST_MILLIS = 5_000;
    private static final int OPERATION_SECONDS = 12;
    private static final String FOREVER = "-1";
    private static final String A_WEEK = String.valueOf(Duration.ofDays(7).toMillis());

    private final KafkaAdmin admin;
    private final NewTopic[] topics;
    private volatile boolean exist;

    /** @param settings how the service reaches Kafka, from its own configuration */
    EventTopics(Map<String, Object> settings, Collection<String> topics, String service) {
        this.admin = topicCreator(settings);
        this.topics = topics.stream()
                .map(topic -> TopicBuilder.name(topic)
                        .partitions(PARTITIONS)
                        .config(TopicConfig.RETENTION_MS_CONFIG, topic.startsWith(service + ".") ? A_WEEK : FOREVER)
                        .build())
                .toArray(NewTopic[]::new);
    }

    /**
     * Creates the ones that are missing. Call it before the topics are needed and not at startup, so that a service
     * starts without Kafka.
     *
     * @return whether they all exist now. If not, Kafka isn't answering
     */
    public boolean create() {
        if (!exist) {
            try {
                admin.createOrModifyTopics(topics);
                exist = true;
            } catch (KafkaException e) {
                log.warn("Kafka is not answering, so the topics can't be created: {}", e.getMessage());
            }
        }
        return exist;
    }

    /** Left alone, this client waits a minute for a Kafka that is down, and logs thousands of lines a second. */
    private static KafkaAdmin topicCreator(Map<String, Object> adminSettings) {
        Map<String, Object> settings = new HashMap<>(adminSettings);
        settings.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, REQUEST_MILLIS);
        settings.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, REQUEST_MILLIS);
        settings.put(AdminClientConfig.METADATA_RECOVERY_STRATEGY_CONFIG, MetadataRecoveryStrategy.NONE.name);
        KafkaAdmin admin = new KafkaAdmin(settings);
        admin.setOperationTimeout(OPERATION_SECONDS);
        return admin;
    }
}

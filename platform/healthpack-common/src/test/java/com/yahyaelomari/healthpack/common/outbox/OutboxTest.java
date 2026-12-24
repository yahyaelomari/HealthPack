package com.yahyaelomari.healthpack.common.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import com.yahyaelomari.healthpack.common.scheduling.ScheduledJobsAutoConfiguration;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;

/** The outbox between a real PostgreSQL and a real RabbitMQ. The tests start the relay themselves. */
@SpringBootTest(
        classes = OutboxTest.App.class,
        properties = {
            "healthpack.outbox.enabled=true",
            "healthpack.scheduled-jobs.enabled=true",
            "healthpack.outbox.interval=1h",
            "spring.rabbitmq.publisher-confirm-type=correlated",
            "spring.rabbitmq.publisher-returns=true",
        })
class OutboxTest {

    // Started once and never stopped here: Ryuk removes them when the test run ends.
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17-alpine").withInitScript("outbox.sql");
    private static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4-management-alpine");

    private static final Set<String> OBSERVED = ConcurrentHashMap.newKeySet();

    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration({
        DataSourceAutoConfiguration.class,
        DataSourceTransactionManagerAutoConfiguration.class,
        TransactionAutoConfiguration.class,
        JdbcTemplateAutoConfiguration.class,
        JdbcClientAutoConfiguration.class,
        JacksonAutoConfiguration.class,
        RabbitAutoConfiguration.class,
        ScheduledJobsAutoConfiguration.class,
        OutboxAutoConfiguration.class,
    })
    static class App {

        @Bean
        ObservationRegistry observations() {
            ObservationRegistry registry = ObservationRegistry.create();
            registry.observationConfig().observationHandler(new ObservationHandler<>() {
                @Override
                public void onStart(Observation.Context context) {
                    OBSERVED.add(context.getName());
                }

                @Override
                public boolean supportsContext(Observation.Context context) {
                    return true;
                }
            });
            return registry;
        }
    }

    @Autowired
    private Outbox outbox;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private RabbitAdmin admin;

    @Autowired
    private LockProvider locks;

    @Autowired
    private ApplicationContext context;

    private final String queue = "test." + UUID.randomUUID();

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry properties) {
        POSTGRES.start();
        RABBIT.start();
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
        properties.add("spring.rabbitmq.host", RABBIT::getHost);
        properties.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        properties.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        properties.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
    }

    @BeforeEach
    void emptyOutbox() {
        jdbc.sql("DELETE FROM outbox_message").update();
        admin.declareQueue(new Queue(queue));
    }

    @Test
    void aSavedMessageArrivesWithItsIdTypeAndCorrelationId() {
        UUID id;
        try (MDC.MDCCloseable ignored = CorrelationId.open("web-app-0001")) {
            id = transaction.execute(tx -> outbox.add(queue, "appointment-booked", Map.of("appointmentId", "42")));
        }

        relay.sendWaiting();

        Message received = receive().orElseThrow();
        assertThat(new String(received.getBody(), StandardCharsets.UTF_8)).isEqualTo("{\"appointmentId\": \"42\"}");
        assertThat(received.getMessageProperties().getMessageId()).isEqualTo(id.toString());
        assertThat(received.getMessageProperties().getType()).isEqualTo("appointment-booked");
        assertThat(received.getMessageProperties().<String>getHeader(CorrelationId.HEADER))
                .isEqualTo("web-app-0001");
        assertThat(waiting()).isZero();
    }

    @Test
    void sendingAMessageIsObservedSoThatItsTraceGoesOn() {
        OBSERVED.clear();
        transaction.executeWithoutResult(tx -> outbox.add(queue, "appointment-booked", Map.of()));

        relay.sendWaiting();

        assertThat(OBSERVED).contains("spring.rabbit.template");
    }

    @Test
    void aMessageDisappearsWithTheChangeItBelongsTo() {
        transaction.executeWithoutResult(tx -> {
            outbox.add(queue, "appointment-booked", Map.of());
            tx.setRollbackOnly();
        });

        relay.sendWaiting();

        assertThat(receive()).isEmpty();
    }

    @Test
    void aMessageThatBelongsToNoTransactionIsRefused() {
        Map<String, String> data = Map.of();

        assertThatThrownBy(() -> outbox.add(queue, "appointment-booked", data))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void messagesArriveInTheOrderTheyWereStoredEvenAcrossBatches() {
        transaction.executeWithoutResult(
                tx -> IntStream.range(0, 250).forEach(number -> outbox.add(queue, "numbered", number)));

        relay.sendWaiting();

        assertThat(IntStream.range(0, 250).mapToObj(number -> bodyOf(receive().orElseThrow())))
                .containsExactlyElementsOf(
                        IntStream.range(0, 250).mapToObj(String::valueOf).toList());
        assertThat(waiting()).isZero();
    }

    @Test
    void aMessageForAMissingQueueWaitsAndDoesNotHoldUpTheOthers() {
        String missing = "test." + UUID.randomUUID();
        transaction.executeWithoutResult(tx -> {
            // More than the relay sends at once
            IntStream.range(0, 150).forEach(number -> outbox.add(missing, "early", number));
            outbox.add(queue, "fine", 2);
        });

        relay.sendWaiting();
        assertThat(receive()).isPresent();
        assertThat(waiting()).isEqualTo(150);

        admin.declareQueue(new Queue(missing));
        relay.sendWaiting();
        assertThat(waiting()).isZero();
    }

    @Test
    void messagesWaitWhileTheBrokerIsDown() {
        CachingConnectionFactory nobodyThere = new CachingConnectionFactory("localhost", 1);
        nobodyThere.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        nobodyThere.setPublisherReturns(true);
        transaction.executeWithoutResult(tx -> outbox.add(queue, "appointment-booked", Map.of()));

        new OutboxRelay(jdbc, new RabbitSender(nobodyThere, context)).sendWaiting();

        assertThat(waiting()).isOne();
    }

    @Test
    void aBrokerConnectionThatCannotConfirmIsRefusedAtStartup() {
        CachingConnectionFactory silent = new CachingConnectionFactory("localhost", 1);

        assertThatThrownBy(() -> new RabbitSender(silent, context)).hasMessageContaining("publisher-confirm-type");
    }

    @Test
    void theRelayDoesNothingWhileAnotherCopyOfTheServiceIsSending() {
        transaction.executeWithoutResult(tx -> outbox.add(queue, "appointment-booked", Map.of()));
        SimpleLock otherCopy = locks.lock(
                        new LockConfiguration(Instant.now(), "outbox-relay", Duration.ofMinutes(1), Duration.ZERO))
                .orElseThrow();

        relay.sendWaiting();
        assertThat(waiting()).isOne();

        otherCopy.unlock();
        relay.sendWaiting();
        assertThat(waiting()).isZero();
    }

    @Test
    void howLongTheOldestMessageHasBeenWaitingIsReported() {
        MeterRegistry meters = new SimpleMeterRegistry();
        context.getBean(OutboxAge.class).bindTo(meters);
        Gauge age = meters.get("healthpack.outbox.age").tag("outbox", "messages").gauge();
        assertThat(age.value()).isZero();

        transaction.executeWithoutResult(tx -> {
            outbox.add(queue, "appointment-booked", Map.of());
            outbox.add(queue, "appointment-booked", Map.of());
        });
        jdbc.sql("""
                        UPDATE outbox_message SET created_at = now() - interval '90 seconds'
                        WHERE position = (SELECT min(position) FROM outbox_message)""").update();

        assertThat(age.value()).isBetween(90.0, 120.0);
    }

    private Optional<Message> receive() {
        return Optional.ofNullable(rabbit.receive(queue, 300));
    }

    private static String bodyOf(Message message) {
        return new String(message.getBody(), StandardCharsets.UTF_8);
    }

    private int waiting() {
        return jdbc.sql("SELECT count(*) FROM outbox_message")
                .query(Integer.class)
                .single();
    }
}

package com.yahyaelomari.healthpack.ai.grpc;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** Connections end after a minute. An answer that is still being written then must not end with them. */
class LongestAnswerTest {

    @Test
    void aConnectionThatEndsWaitsForTheLongestAnswer() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .run(context -> {
                    Binder settings = Binder.get(context.getEnvironment());
                    Duration longest = settings.bind("healthpack.ai.longest-answer", Duration.class)
                            .get();
                    Duration wait = settings.bind(
                                    "spring.grpc.server.keepalive.connection.grace-period", Duration.class)
                            .get();

                    assertThat(wait).isGreaterThan(longest);
                });
    }
}

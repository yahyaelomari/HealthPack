package com.yahyaelomari.healthpack.common.tracing;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class TracePrivacyAutoConfigurationTest {

    private final ApplicationContextRunner service = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(TracePrivacyAutoConfiguration.class));

    @ParameterizedTest
    @CsvSource({
        "http.uri, http://gateway/api/v1/patients?lastName=Invented, http://gateway/api/v1/patients",
        "http.url, /api/v1/patients?birthDate=1931-02-03,            /api/v1/patients",
        "http.url, /api/v1/patients/42,                             /api/v1/patients/42",
    })
    void whatFollowsTheQuestionMarkIsDropped(String key, String recorded, String kept) {
        Observation.Context context = new Observation.Context();
        context.addHighCardinalityKeyValue(KeyValue.of(key, recorded));

        assertThat(filtered(context).getHighCardinalityKeyValue(key).getValue()).isEqualTo(kept);
    }

    @Test
    void anythingElseIsLeftAlone() {
        Observation.Context context = new Observation.Context();
        context.addHighCardinalityKeyValue(KeyValue.of("db.operation", "why?"));

        assertThat(filtered(context).getHighCardinalityKeyValues())
                .containsExactly(KeyValue.of("db.operation", "why?"));
    }

    private Observation.Context filtered(Observation.Context context) {
        service.run(started -> started.getBean(ObservationFilter.class).map(context));
        return context;
    }
}

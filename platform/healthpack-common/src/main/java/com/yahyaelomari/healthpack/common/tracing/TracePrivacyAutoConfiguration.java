package com.yahyaelomari.healthpack.common.tracing;

import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationFilter;
import java.util.List;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Keeps patient data out of the traces. A patient search has the name and birth date in its URL, after
 * the question mark, and Spring records whole URLs. The path stays: it holds only IDs.
 */
@AutoConfiguration
public class TracePrivacyAutoConfiguration {

    /** What the gateway and Spring's HTTP clients call the URL. */
    private static final List<String> URL_KEYS = List.of("http.uri", "http.url");

    @Bean
    ObservationFilter urlsWithoutQuery() {
        return TracePrivacyAutoConfiguration::dropQueries;
    }

    private static Observation.Context dropQueries(Observation.Context context) {
        for (String key : URL_KEYS) {
            KeyValue url = context.getHighCardinalityKeyValue(key);
            if (url != null && url.getValue().contains("?")) {
                String path = url.getValue().substring(0, url.getValue().indexOf('?'));
                context.addHighCardinalityKeyValue(KeyValue.of(key, path));
            }
        }
        return context;
    }
}

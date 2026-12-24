package com.yahyaelomari.healthpack.bff.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.bff.support.AbstractIntegrationTest;
import graphql.introspection.Introspection;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

/** As in production, where nobody can ask for the schema. */
@TestPropertySource(properties = "GRAPHQL_INTROSPECTION_ENABLED=false")
@DirtiesContext
class ProductionSettingsTest extends AbstractIntegrationTest {

    /** The setting counts for the whole JVM, and the other tests run in it too. */
    @AfterAll
    static void allowItAgain() {
        Introspection.enabledJvmWide(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{ __schema { types { name } } }", "{ __type(name: \"Patient\") { fields { name } } }"})
    void theSchemaCannotBeReadOut(String query) {
        Answer answer = ask(practitioner(), query);

        assertThat(answer.errors()).containsExactly(" IntrospectionDisabled");
        assertThat(answer.json().toString()).doesNotContain("prescriptions");
    }
}

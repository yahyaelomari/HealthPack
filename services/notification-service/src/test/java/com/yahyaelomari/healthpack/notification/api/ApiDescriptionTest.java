package com.yahyaelomari.healthpack.notification.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.yahyaelomari.healthpack.notification.support.AbstractIntegrationTest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The web app generates its types from the copy in web/openapi. When this fails, the API changed: write a new
 * copy with {@code scripts/api-descriptions.sh notification-service}, and the web app's build shows what it breaks.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ApiDescriptionTest extends AbstractIntegrationTest {

    private static final Path COPY = Path.of("../../web/openapi/notification.json");

    @Autowired
    private MockMvc mockMvc;

    private final JsonMapper json = new JsonMapper();

    @Test
    void theWebAppKnowsThisApi() throws Exception {
        JsonNode api = json.readTree(
                mockMvc.perform(get("/v3/api-docs")).andReturn().getResponse().getContentAsByteArray());
        if (Boolean.getBoolean("healthpack.write-api-description")) {
            write(api);
        }

        assertThat(json.readTree(COPY.toFile())).isEqualTo(api);
    }

    private void write(JsonNode api) throws IOException {
        Files.createDirectories(COPY.getParent());
        Files.writeString(COPY, json.writerWithDefaultPrettyPrinter().writeValueAsString(api) + "\n");
    }
}

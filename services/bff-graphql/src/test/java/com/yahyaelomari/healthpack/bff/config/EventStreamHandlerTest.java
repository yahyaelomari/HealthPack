package com.yahyaelomari.healthpack.bff.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.yahyaelomari.healthpack.bff.live.LiveProperties;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.graphql.server.WebGraphQlHandler;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.function.RouterFunctions;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/** LiveRecordTest has the rest, over real HTTP. */
@ExtendWith(OutputCaptureExtension.class)
class EventStreamHandlerTest {

    private static final LiveProperties SETTINGS = new LiveProperties(
            List.of(), Duration.ofSeconds(1), Duration.ofSeconds(1), Duration.ofMinutes(1), 5, Duration.ofSeconds(15));

    /** Without "complete", but the connection isn't left hanging, so the browser connects again. */
    @Test
    void aBugEndsTheConnectionAndIsLogged(CapturedOutput log) throws Exception {
        WebGraphQlHandler broken = mock(WebGraphQlHandler.class);
        when(broken.handleRequest(any())).thenReturn(Mono.error(new IllegalStateException("a bug")));
        EventStreamHandler handler = new EventStreamHandler(broken, SETTINGS, Schedulers.parallel());
        MockMvc mockMvc = MockMvcBuilders.routerFunctions(RouterFunctions.route()
                        .POST("/graphql", handler::handleRequest)
                        .build())
                .build();

        MvcResult result = mockMvc.perform(post("/graphql")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"subscription { recordChanged(patientId: 1) }\"}"))
                .andReturn();
        result.getAsyncResult(Duration.ofSeconds(10).toMillis());

        assertThat(result.getResponse().getContentAsString()).isEqualTo(":\n\n");
        assertThat(log).contains("A stream of events broke off", "a bug");
    }
}

package com.yahyaelomari.healthpack.common.correlation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.ServletException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Test
    void theRequestsIdIsInTheLogsAndInTheAnswer() throws Exception {
        request.addHeader(CorrelationId.HEADER, "from-the-gateway");
        AtomicReference<String> inTheLogs = new AtomicReference<>();

        filter.doFilter(request, response, (req, res) -> inTheLogs.set(CorrelationId.current()));

        assertThat(inTheLogs).hasValue("from-the-gateway");
        assertThat(response.getHeader(CorrelationId.HEADER)).isEqualTo("from-the-gateway");
    }

    @Test
    void theThreadIsCleanAfterwardsEvenWhenTheRequestFails() {
        assertThatThrownBy(() -> filter.doFilter(request, response, (req, res) -> {
                    throw new ServletException("broken");
                }))
                .isInstanceOf(ServletException.class);

        assertThat(CorrelationId.current()).isNull();
        assertThat(response.getHeader(CorrelationId.HEADER)).isNotBlank();
    }
}

package io.vvue.platform.logging;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.*;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

import static org.assertj.core.api.Assertions.*;

class LoggingTest {
    final Logger log = (Logger) LoggerFactory.getLogger("io.vvue.platform.http");
    final ListAppender<ILoggingEvent> events = new ListAppender<>();
    final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/items/private-item");
    final MockHttpServletResponse response = new MockHttpServletResponse();
    final VvueRequestLoggingFilter filter = new VvueRequestLoggingFilter("probe", true, true);

    @BeforeEach void capture() {
        events.start();
        log.addAppender(events);
    }
    @AfterEach void clean() {
        MDC.clear();
        log.detachAppender(events);
        events.stop();
    }

    @Test void autoConfigurationBacksOff() {
        var runner = new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(VvueLoggingAutoConfiguration.class));
        runner.run(ctx -> assertThat(ctx).hasSingleBean(VvueRequestLoggingFilter.class));
        runner.withPropertyValues("vvue.logging.enabled=false")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(VvueRequestLoggingFilter.class));
        runner.withBean(VvueRequestLoggingFilter.class, () -> filter)
                .run(ctx -> assertThat(ctx.getBean(VvueRequestLoggingFilter.class)).isSameAs(filter));
    }

    @Test void trustedIdAndSensitiveFields() throws Exception {
        request.addHeader("X-Request-Id", "abc-123");
        request.addHeader("Authorization", "Bearer private-token");
        request.setQueryString("password=private-query");
        request.setContent("private-body".getBytes());
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/items/{id}");
        MDC.put("traceId", "parent");
        filter.doFilter(request, response, (req, res) -> {
            assertThat(MDC.get("requestId")).isEqualTo("abc-123");
            assertThat(MDC.get("traceId")).isEqualTo("parent");
            response.setStatus(201);
        });
        assertThat(response.getHeader("X-Request-Id")).isEqualTo("abc-123");
        assertThat(MDC.get("requestId")).isNull();
        assertThat(MDC.get("traceId")).isEqualTo("parent");
        assertThat(events.list).hasSize(1);
        assertThat(events.list.get(0).getFormattedMessage()).contains("/items/{id}", "201", "abc-123")
                .doesNotContain("private-");
    }

    @Test void failuresRestoreContextAndRejectInvalidId() {
        MDC.put("requestId", "prior");
        request.addHeader("X-Request-Id", "bad\r\nvalue");
        assertThatThrownBy(() -> filter.doFilter(request, response, (req, res) -> {
            MDC.put("traceId", "temporary");
            throw new ServletException("private-exception");
        })).isInstanceOf(ServletException.class);
        assertThat(response.getHeader("X-Request-Id")).matches("[a-f0-9-]{36}");
        assertThat(MDC.get("requestId")).isEqualTo("prior");
        assertThat(MDC.get("traceId")).isNull();
        assertThat(events.list.get(0).getFormattedMessage()).contains("500", "unmatched")
                .doesNotContain("private-", "bad");
    }

    @Test void asynchronousResponseLogsOnlyOnCompletion() throws Exception {
        request.setAsyncSupported(true);
        filter.doFilter(request, response, (req, res) -> req.startAsync(req, res));
        assertThat(MDC.get("requestId")).isNull();
        assertThat(events.list).isEmpty();
        response.setStatus(202);
        request.getAsyncContext().complete();
        assertThat(events.list).hasSize(1);
        assertThat(events.list.get(0).getFormattedMessage()).contains("202", response.getHeader("X-Request-Id"));
    }
}

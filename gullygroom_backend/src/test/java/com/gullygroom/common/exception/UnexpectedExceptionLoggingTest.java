package com.gullygroom.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;

class UnexpectedExceptionLoggingTest {
    @Test
    void syntheticSecretAndRawUriStayOutOfUnhandledErrorLog() {
        Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        ListAppender<ILoggingEvent> captured = new ListAppender<>();
        captured.start();
        logger.addAppender(captured);
        MDC.put("correlationId", "synthetic-cid");
        try {
            var request = new MockHttpServletRequest("GET", "/api/v1/test-probes/private-person-name");
            request.setAttribute(org.springframework.web.servlet.HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,
                "/api/v1/test-probes/{id}");
            new GlobalExceptionHandler(Clock.systemUTC()).handleUnexpectedException(
                new IllegalStateException("SELECT * FROM users WHERE secret='leaked_password'"), request);
            assertThat(captured.list).hasSize(1);
            ILoggingEvent event = captured.list.getFirst();
            assertThat(event.getFormattedMessage()).contains("synthetic-cid")
                .doesNotContain("private-person-name", "leaked_password", "SELECT * FROM users");
            assertThat(event.getThrowableProxy()).isNull();
        } finally {
            MDC.remove("correlationId");
            logger.detachAppender(captured);
            captured.stop();
        }
    }
}

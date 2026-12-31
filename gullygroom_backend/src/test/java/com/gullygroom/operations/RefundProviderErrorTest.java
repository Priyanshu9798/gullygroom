package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.assertThat;
import java.nio.charset.StandardCharsets;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

class RefundProviderErrorTest {
    @Test
    void extractsMockRazorpayRejectionWithoutIdentifiers() {
        byte[] mock = """
            {"error":{"code":"BAD_REQUEST_ERROR","description":"Refund unavailable for pay_1234567890123456; contact a@example.com"}}
            """.getBytes(StandardCharsets.UTF_8);
        var detail = RefundProviderError.from(mock);
        assertThat(detail.code()).isEqualTo("BAD_REQUEST_ERROR");
        assertThat(detail.description()).contains("Refund unavailable").contains("redacted")
            .doesNotContain("pay_1234567890123456", "a@example.com");
    }

    @Test
    void rejectsMalformedAndOversizedBodies() {
        assertThat(RefundProviderError.from("not json".getBytes(StandardCharsets.UTF_8)).code())
            .isEqualTo("UNAVAILABLE");
        assertThat(RefundProviderError.from(new byte[8193]).description()).isEqualTo("Unavailable");
    }

    @Test
    void emittedMockRefundErrorOmitsPaymentIdAndEmail() {
        byte[] mock = """
            {"error":{"code":"BAD_REQUEST_ERROR","description":"Refund unavailable for pay_1234567890123456; contact a@example.com"}}
            """.getBytes(StandardCharsets.UTF_8);
        var logger = (Logger) LoggerFactory.getLogger(RefundQueue.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            RefundQueue.logProviderRejection(
                HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "Bad Request", null, mock, StandardCharsets.UTF_8),
                300, 1);
            assertThat(appender.list).hasSize(1);
            assertThat(appender.list.getFirst().getFormattedMessage())
                .contains("status=400", "error_code=BAD_REQUEST_ERROR", "amount_paise=300", "attempt=1")
                .doesNotContain("pay_1234567890123456", "a@example.com");
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}

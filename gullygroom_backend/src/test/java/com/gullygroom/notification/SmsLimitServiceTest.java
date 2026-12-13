package com.gullygroom.notification;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.gullygroom.common.exception.RateLimitExceededException;
import com.gullygroom.common.exception.ServiceUnavailableException;
import com.gullygroom.config.NotificationProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

class SmsLimitServiceTest {

    private SmsLimitService service(
            StringRedisTemplate redisTemplate,
            int daily,
            int monthly
    ) {
        NotificationProperties properties = new NotificationProperties(
                "none", "", "", "GullyGroom",
                "2factor", "key", "", "", "", true,
                new NotificationProperties.SmsLimits(daily, monthly));
        return new SmsLimitService(
                redisTemplate,
                properties,
                Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void permitsAtomicReservationBelowLimits() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenReturn(List.of(1, 1, 1));

        SmsLimitService service = service(redisTemplate, 100, 1000);
        service.reserveSend();
    }

    @Test
    void rejectsDailyOrMonthlyLimitWithoutRollingBackReservation() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenReturn(List.of(0, 100, 1000));

        SmsLimitService service = service(redisTemplate, 100, 1000);
        assertThatThrownBy(service::reserveSend)
                .isInstanceOf(RateLimitExceededException.class);
    }

    @Test
    void failsClosedIfRedisIsUnavailable() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenThrow(new DataAccessResourceFailureException("Redis down"));

        SmsLimitService service = service(redisTemplate, 100, 1000);
        assertThatThrownBy(service::reserveSend)
                .isInstanceOf(ServiceUnavailableException.class);
    }
}

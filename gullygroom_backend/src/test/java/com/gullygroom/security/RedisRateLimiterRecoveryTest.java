package com.gullygroom.security;

import com.gullygroom.common.exception.ServiceUnavailableException;
import com.gullygroom.common.exception.RateLimitExceededException;
import com.gullygroom.config.RateLimitProperties;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RedisRateLimiterRecoveryTest {
    @Test void failsClosedDuringOutageAndResumesAfterRecovery() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(any(), anyList(), any())).thenThrow(new DataAccessResourceFailureException("down"))
                .thenReturn(List.of(1L, 60000L));
        RedisRateLimiter limiter = new RedisRateLimiter(redis,
                new RateLimitProperties(true, Map.of("login", new RateLimitProperties.LimitRule(2, 60))));
        assertThrows(ServiceUnavailableException.class, () -> limiter.checkLimit("login", "peer"));
        assertDoesNotThrow(() -> limiter.checkLimit("login", "peer"));
    }

    @Test void retryAfterRoundsUpRemainingTtl() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(any(), anyList(), any())).thenReturn(List.of(3L, 1501L));
        RedisRateLimiter limiter = new RedisRateLimiter(redis,
                new RateLimitProperties(true, Map.of("login", new RateLimitProperties.LimitRule(2, 60))));
        RateLimitExceededException error = assertThrows(RateLimitExceededException.class,
                () -> limiter.checkLimit("login", "peer"));
        assertEquals(2L, error.getRetryAfterSeconds());
    }
}

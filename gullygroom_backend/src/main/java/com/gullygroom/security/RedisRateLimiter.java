package com.gullygroom.security;

import com.gullygroom.common.exception.RateLimitExceededException;
import com.gullygroom.common.exception.ServiceUnavailableException;
import com.gullygroom.config.RateLimitProperties;
import com.gullygroom.operations.SlotTrace;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

/**
 * Atomic Redis fixed-window rate limiter using a Lua script.
 * Fails closed with HTTP 503 if Redis is unavailable on security-sensitive endpoints.
 */
@Service
public class RedisRateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RedisRateLimiter.class);

    private static final DefaultRedisScript<List> RATE_LIMIT_SCRIPT = new DefaultRedisScript<>(
            """
            local current = redis.call('INCR', KEYS[1])
            if current == 1 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            local ttl = redis.call('PTTL', KEYS[1])
            return {current, ttl}
            """,
            List.class);

    private final StringRedisTemplate redisTemplate;
    private final RateLimitProperties properties;

    public RedisRateLimiter(StringRedisTemplate redisTemplate, RateLimitProperties properties) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
    }

    public void checkDualLimit(String action, String ipKey, String identityKey) {
        checkLimit(action + ":ip", action, ipKey);
        if (identityKey != null && !identityKey.isBlank()) {
            checkLimit(action + ":id", action, identityKey);
        }
    }

    public void checkSmsSendLimits(String ipKey, String userKey, String mobileKey) {
        checkLimit("sms-otp-send:ip", "sms-otp-send", ipKey);
        checkLimit("sms-otp-send:user", "sms-otp-send", userKey);
        checkLimit("sms-otp-send:mobile", "sms-otp-send", mobileKey);
    }

    public void checkSmsVerifyLimits(String ipKey, String userKey, String mobileKey) {
        checkLimit("sms-otp-verify:ip", "sms-otp-verify", ipKey);
        checkLimit("sms-otp-verify:user", "sms-otp-verify", userKey);
        checkLimit("sms-otp-verify:mobile", "sms-otp-verify", mobileKey);
    }

    public void checkLimit(String action, String scopeKey) {
        checkLimit(action, action, scopeKey);
    }

    private void checkLimit(String bucketPrefix, String ruleName, String scopeKey) {
        if (!properties.enabled()) {
            return;
        }
        RateLimitProperties.LimitRule rule = properties.ruleFor(ruleName);
        String redisKey = "gg:rl:" + bucketPrefix + ":" + scopeKey;
        long windowMillis = rule.windowSeconds() * 1000L;

        List<?> result;
        try {
            result = SlotTrace.time("redis_rate_limit", () -> redisTemplate.execute(
                    RATE_LIMIT_SCRIPT,
                    List.of(redisKey),
                    String.valueOf(windowMillis)));
        } catch (DataAccessException ex) {
            log.error("Redis unavailable during rate limit check for rule={} exceptionType={}", ruleName, ex.getClass().getSimpleName());
            throw new ServiceUnavailableException(
                    "Authentication security service is temporarily unavailable. Please retry shortly.");
        }

        if (result == null || result.size() < 2) {
            throw new ServiceUnavailableException(
                    "Authentication security service returned an invalid rate-limit state.");
        }

        long count = ((Number) result.get(0)).longValue();
        long pttlMillis = ((Number) result.get(1)).longValue();
        if (count > rule.maxRequests()) {
            long retryAfter = Math.max(1L, (pttlMillis + 999L) / 1000L);
            throw new RateLimitExceededException(
                    retryAfter,
                    "Too many requests. Please try again in " + retryAfter + " seconds.");
        }
    }
}

package com.gullygroom.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Configures Spring Data Redis connectivity for future OTP expiry, rate limiting,
 * temporary booking locks, and short-lived caching.
 *
 * <p><strong>Resilience policy:</strong> PostgreSQL is the authoritative source of truth for
 * confirmed bookings and financial records. Read-only discovery/caching degrades to PostgreSQL
 * if Redis is unreachable, while security-critical flows (OTP verification, rate-limiting)
 * fail closed in production.
 */
@Configuration
public class RedisConfig {

    @Bean
    public StringRedisTemplate stringRedisTemplate(RedisConnectionFactory connectionFactory) {
        return new StringRedisTemplate(connectionFactory);
    }
}

package com.gullygroom.notification;

import com.gullygroom.common.exception.RateLimitExceededException;
import com.gullygroom.common.exception.ServiceUnavailableException;
import com.gullygroom.config.NotificationProperties;
import java.time.Clock;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Service
public class SmsLimitService {

    private static final Logger log = LoggerFactory.getLogger(SmsLimitService.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyy-MM");

    private static final DefaultRedisScript<List> RESERVE_SCRIPT = new DefaultRedisScript<>(
            """
            local daily = redis.call('INCR', KEYS[1])
            if daily == 1 then redis.call('EXPIRE', KEYS[1], ARGV[3]) end
            local monthly = redis.call('INCR', KEYS[2])
            if monthly == 1 then redis.call('EXPIRE', KEYS[2], ARGV[4]) end
            if daily > tonumber(ARGV[1]) or monthly > tonumber(ARGV[2]) then
                redis.call('DECR', KEYS[1])
                redis.call('DECR', KEYS[2])
                return {0, daily - 1, monthly - 1}
            end
            return {1, daily, monthly}
            """,
            List.class);

    private final StringRedisTemplate redisTemplate;
    private final NotificationProperties properties;
    private final Clock clock;

    public SmsLimitService(
            StringRedisTemplate redisTemplate,
            NotificationProperties properties,
            Clock clock
    ) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.clock = clock;
    }

    public void reserveSend() {
        ZonedDateTime utc = ZonedDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        String day = utc.format(DAY);
        String month = String.format("%04d-%02d", utc.getYear(), utc.getMonthValue());
        String dailyKey = "gg:sms:daily:" + day;
        String monthlyKey = "gg:sms:monthly:" + month;
        int dailyLimit = properties.smsLimits().dailyLimit();
        int monthlyLimit = properties.smsLimits().monthlyLimit();

        try {
            List<?> result = redisTemplate.execute(
                    RESERVE_SCRIPT,
                    List.of(dailyKey, monthlyKey),
                    String.valueOf(dailyLimit),
                    String.valueOf(monthlyLimit),
                    String.valueOf(2 * 24 * 60 * 60),
                    String.valueOf(32 * 24 * 60 * 60));
            if (result == null || result.isEmpty()) {
                throw new ServiceUnavailableException("SMS spending-limit service is unavailable.");
            }
            long allowed = ((Number) result.get(0)).longValue();
            if (allowed == 0) {
                throw new RateLimitExceededException(
                        3600,
                        "SMS sending limit reached. Please try later.");
            }
        } catch (DataAccessException ex) {
            log.error("Redis unavailable during atomic SMS spending-limit reservation");
            throw new ServiceUnavailableException("SMS security service is temporarily unavailable.");
        }
    }
}

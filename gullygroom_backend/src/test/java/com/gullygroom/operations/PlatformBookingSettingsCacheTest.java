package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class PlatformBookingSettingsCacheTest {
    @Test void cacheExpiresAndDatabaseFailureDoesNotServeStaleBusinessPolicy() {
        JdbcTemplate db=mock(JdbcTemplate.class);
        AtomicReference<Instant> now=new AtomicReference<>(Instant.parse("2026-12-31T00:00:00Z"));
        Clock clock=new Clock() {
            public ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(ZoneId zone) { return this; }
            public Instant instant() { return now.get(); }
        };
        when(db.queryForObject(anyString(), any(RowMapper.class)))
            .thenReturn(new PlatformBookingSettings.Snapshot(1,10,10))
            .thenThrow(new IllegalStateException("Database unavailable"));
        PlatformBookingSettings settings=new PlatformBookingSettings(db,clock);
        assertThat(settings.current().revision()).isEqualTo(1);
        now.set(now.get().plusSeconds(4));
        assertThat(settings.current().revision()).isEqualTo(1);
        verify(db,times(1)).queryForObject(anyString(), any(RowMapper.class));
        now.set(now.get().plusSeconds(2));
        assertThatThrownBy(settings::current).isInstanceOf(IllegalStateException.class);
        verify(db,times(2)).queryForObject(anyString(), any(RowMapper.class));
    }
}

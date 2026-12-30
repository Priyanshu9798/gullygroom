package com.gullygroom.operations;

import com.gullygroom.auth.mfa.AdminMfaService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Database-authoritative booking deadlines. The bounded cache never survives a DB error past its TTL. */
@Service
class PlatformBookingSettings {
    record Snapshot(long revision, int paymentMinutes, int approvalMinutes) {}
    record Update(@NotNull Long expectedRevision,
                  @Min(1) @Max(60) int paymentMinutes,
                  @Min(1) @Max(60) int approvalMinutes,
                  @NotBlank @Size(max=300) String reason) {}
    record History(long revision, long actor, String reason, int paymentMinutes,
                   int approvalMinutes, Instant createdAt) {}

    private final JdbcTemplate db;
    private final Clock clock;
    private volatile Cache cache;
    private record Cache(Snapshot value, Instant expiresAt) {}

    PlatformBookingSettings(JdbcTemplate db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    Snapshot current() {
        Cache found = cache;
        Instant now = clock.instant();
        if (found != null && now.isBefore(found.expiresAt())) return found.value();
        synchronized (this) {
            found = cache;
            now = clock.instant();
            if (found != null && now.isBefore(found.expiresAt())) return found.value();
            Snapshot value = db.queryForObject(
                "select revision,payment_minutes,approval_minutes from platform_booking_settings where id=1",
                (rs, index) -> new Snapshot(rs.getLong(1), rs.getInt(2), rs.getInt(3)));
            cache = new Cache(value, now.plus(Duration.ofSeconds(5)));
            return value;
        }
    }

    @Transactional
    Snapshot update(long actor, Update input) {
        int changed = db.update("""
            update platform_booking_settings
            set revision=revision+1,payment_minutes=?,approval_minutes=?,updated_by=?,updated_at=clock_timestamp()
            where id=1 and revision=?
            """, input.paymentMinutes(), input.approvalMinutes(), actor, input.expectedRevision());
        if (changed != 1) throw new org.springframework.web.server.ResponseStatusException(
            HttpStatus.CONFLICT, "Platform settings changed. Refresh and retry.");
        Snapshot next = new Snapshot(input.expectedRevision()+1, input.paymentMinutes(), input.approvalMinutes());
        db.update("""
            insert into platform_booking_settings_history(revision,actor,reason,payment_minutes,approval_minutes)
            values(?,?,?,?,?)
            """, next.revision(), actor, input.reason().trim(), next.paymentMinutes(), next.approvalMinutes());
        // Keep the old cache until commit; never publish an uncommitted value.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { cache = null; }
        });
        return next;
    }

    List<History> history() {
        return db.query("""
            select revision,actor,reason,payment_minutes,approval_minutes,created_at
            from platform_booking_settings_history order by revision desc limit 50
            """, (rs,index) -> new History(rs.getLong(1),rs.getLong(2),rs.getString(3),
                rs.getInt(4),rs.getInt(5),rs.getTimestamp(6).toInstant()));
    }
}

@RestController
@RequestMapping("/api/v1/admin/platform-settings")
@PreAuthorize("hasRole('ADMIN')")
class PlatformSettingsController {
    private final PlatformBookingSettings settings;
    private final AdminMfaService mfa;

    PlatformSettingsController(PlatformBookingSettings settings, AdminMfaService mfa) {
        this.settings = settings;
        this.mfa = mfa;
    }

    @GetMapping
    PlatformBookingSettings.Snapshot current() { return settings.current(); }

    @GetMapping("/history")
    List<PlatformBookingSettings.History> history() { return settings.history(); }

    @PutMapping
    PlatformBookingSettings.Snapshot update(@AuthenticationPrincipal Jwt jwt,
                                           @Valid @RequestBody PlatformBookingSettings.Update input) {
        mfa.requireFreshMfa(jwt);
        return settings.update(Long.parseLong(jwt.getSubject()), input);
    }
}

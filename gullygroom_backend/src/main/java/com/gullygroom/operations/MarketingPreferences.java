package com.gullygroom.operations;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Customer-owned promotional choices; security and booking mail are independent. */
@RestController
@RequestMapping("/api/v1/users/me/notification-preferences")
class MarketingPreferences {
    private static final Set<String> FIELDS = Set.of(
        "favouriteOffers", "platformOffers", "promotionalEmail");
    private final SalonAccess access;

    MarketingPreferences(SalonAccess access) { this.access = access; }

    @GetMapping
    public Map<String, Object> get() {
        return read(access.customer());
    }

    @PatchMapping
    @Transactional
    public Map<String, Object> update(@RequestBody Map<String, Object> patch) {
        if (patch == null || patch.isEmpty())
            throw new IllegalArgumentException("A preference change is required.");
        var changes = new LinkedHashMap<String, Boolean>();
        patch.forEach((key, value) -> {
            if (!FIELDS.contains(key) || !(value instanceof Boolean enabled))
                throw new IllegalArgumentException("Invalid notification preference.");
            changes.put(key, enabled);
        });
        long customer = access.customer();
        access.db.update("insert into marketing_preferences(recipient) values(?) on conflict do nothing", customer);
        access.one("select recipient from marketing_preferences where recipient=? for update", customer);
        var current = read(customer);
        for (var entry : changes.entrySet()) {
            String column = switch (entry.getKey()) {
                case "favouriteOffers" -> "favourite_offers";
                case "platformOffers" -> "platform_offers";
                case "promotionalEmail" -> "promotional_email";
                default -> throw new IllegalArgumentException("Invalid notification preference.");
            };
            if (entry.getValue().equals(current.get(entry.getKey()))) continue;
            String enabledAt = switch (column) {
                case "favourite_offers" -> "favourite_enabled_at";
                case "platform_offers" -> "platform_enabled_at";
                default -> "email_enabled_at";
            };
            access.db.update("update marketing_preferences set " + column + "=?," + enabledAt +
                "=case when ? then clock_timestamp() else null end,updated_at=clock_timestamp() where recipient=?",
                entry.getValue(), entry.getValue(), customer);
            access.db.update("insert into marketing_consent_changes(recipient,preference,enabled,policy_version,source) " +
                "values(?,?,?,'v1','ACCOUNT_SETTINGS')", customer, column, entry.getValue());
        }
        return read(customer);
    }

    private Map<String, Object> read(long customer) {
        return access.db.queryForMap("""
            select coalesce(p.favourite_offers,false) as "favouriteOffers",
              coalesce(p.platform_offers,false) as "platformOffers",
              coalesce(p.promotional_email,false) as "promotionalEmail",
              coalesce(b.reminder_email,true) as "appointmentReminders",
              coalesce(b.review_opt_in,false) as "reviewReminders"
            from users u left join marketing_preferences p on p.recipient=u.id
            left join booking_preferences b on b.recipient=u.id where u.id=?
            """, customer);
    }
}

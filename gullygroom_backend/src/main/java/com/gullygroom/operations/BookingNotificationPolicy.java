package com.gullygroom.operations;

import java.util.Map;
import java.util.Set;

/** Current authority for a queued booking communication; unknown combinations fail closed. */
final class BookingNotificationPolicy {
    private static final Set<String> CUSTOMER = Set.of(
        "REQUESTED", "APPROVED", "PAYMENT_REQUIRED", "PAYMENT_FAILED", "CONFIRMED",
        "CANCELLED", "DECLINED", "RESCHEDULED", "PROPOSED", "REASSIGNED",
        "REMINDER", "DONE", "REFUND_PROCESSED", "EXPIRED", "PAYMENT_VERIFIED",
        "PAYMENT_PENDING", "REFUND_QUEUED", "REFUND_PENDING", "REFUND_FAILED",
        "REFUND_REVIEW", "DISPUTE_OPEN", "DISPUTE_ACTION_REQUIRED"
    );
    private static final Set<String> OWNER = Set.of(
        "REQUESTED", "CONFIRMED", "CANCELLED", "RESCHEDULED", "REASSIGNED",
        "REMINDER", "CHECKED_IN", "REFUND_PROCESSED", "REFUND_FAILED", "EXPIRED",
        "PAYMENT_VERIFIED", "REFUND_QUEUED", "REFUND_PENDING", "REFUND_REVIEW",
        "SETTLEMENT_FAILED", "SETTLEMENT_REVERSED", "DISPUTE_OPEN", "DISPUTE_ACTION_REQUIRED",
        "DISPUTE_WON", "DISPUTE_LOST", "DISPUTE_CLOSED"
    );
    private static final Set<String> STAFF = Set.of(
        "CONFIRMED", "CANCELLED", "RESCHEDULED", "REASSIGNED", "REMINDER", "CHECKED_IN"
    );

    boolean eligible(Map<String, Object> row) {
        if (!yes(row, "email_verified") || !yes(row, "shop_matches") ||
            !"ACTIVE".equals(row.get("account_status"))) return false;

        String role = (String) row.get("role");
        String audience = (String) row.get("audience");
        String event = (String) row.get("event");
        if (role == null || audience == null || event == null) return false;

        boolean scoped = switch (audience) {
            case "CUSTOMER" -> "CUSTOMER".equals(role) && CUSTOMER.contains(event) &&
                yes(row, "booking_customer");
            case "OWNER" -> "OWNER".equals(role) && OWNER.contains(event) && yes(row, "owns");
            case "STAFF" -> staffRole(role) && STAFF.contains(event) &&
                yes(row, "member") && yes(row, "assigned");
            case "PREVIOUS" -> staffRole(role) && "REASSIGNED".equals(event) &&
                yes(row, "member");
            case "RECEPTION" -> staffRole(role) && "CONFIRMED".equals(event) &&
                yes(row, "member") && yes(row, "reception") && yes(row, "reception_actor");
            case "ADMIN" -> "ADMIN".equals(role) && yes(row, "admin_allowed") &&
                yes(row, "admin_mfa_enabled") && Set.of("PAYMENT_PENDING", "REFUND_FAILED", "REFUND_REVIEW",
                    "SETTLEMENT_FAILED", "SETTLEMENT_REVERSED", "DISPUTE_OPEN", "DISPUTE_ACTION_REQUIRED",
                    "DISPUTE_UNDER_REVIEW", "DISPUTE_WON", "DISPUTE_LOST", "DISPUTE_CLOSED",
                    "RECONCILIATION_MISSING_SETTLEMENT").contains(event);
            default -> false;
        };
        if (!scoped) return false;
        if ("REMINDER".equals(event) &&
            (!yes(row, "opted") || !yes(row, "future") || !"CONFIRMED".equals(row.get("state"))))
            return false;
        if ("PAYMENT_PENDING".equals(event) && !yes(row, "payment_unresolved")) return false;
        if ("PAYMENT_FAILED".equals(event) && !yes(row, "payment_failed")) return false;
        if ("PAYMENT_VERIFIED".equals(event) && (!yes(row, "payment_captured") ||
            !(row.get("amount_paise") instanceof Number amount) || amount.longValue()<=0)) return false;
        if ("PAYMENT_VERIFIED".equals(event) && "OWNER".equals(audience) &&
            !yes(row, "booking_payment")) return false;
        if (event.startsWith("REFUND_") && !yes(row, "refund_matches")) return false;
        if (event.startsWith("SETTLEMENT_") && !yes(row, "settlement_matches")) return false;
        if (event.startsWith("DISPUTE_") && !yes(row, "dispute_matches")) return false;
        if (event.startsWith("RECONCILIATION_") && !yes(row, "incident_matches")) return false;
        return !"PAYMENT_REQUIRED".equals(event) || "PAY".equals(row.get("state"));
    }

    private static boolean staffRole(String role) {
        return "STAFF".equals(role) || "OWNER".equals(role);
    }

    private static boolean yes(Map<String, Object> row, String key) {
        return Boolean.TRUE.equals(row.get(key));
    }
}

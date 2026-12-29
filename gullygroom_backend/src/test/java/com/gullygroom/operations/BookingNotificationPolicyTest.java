package com.gullygroom.operations;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BookingNotificationPolicyTest {
    private final BookingNotificationPolicy policy = new BookingNotificationPolicy();

    private Map<String, Object> row(String audience, String event, String role) {
        var row = new HashMap<String, Object>();
        row.put("audience", audience);
        row.put("event", event);
        row.put("role", role);
        row.put("email_verified", true);
        row.put("account_status", "ACTIVE");
        row.put("shop_matches", true);
        row.put("owns", false);
        row.put("assigned", false);
        row.put("member", false);
        row.put("reception", false);
        row.put("reception_actor", false);
        row.put("booking_customer", false);
        row.put("opted", true);
        row.put("future", true);
        row.put("state", "CONFIRMED");
        return row;
    }

    @Test void reconciliationAlertRequiresCurrentAdministratorAndUnblockedOpenIncident() {
        var row = row("ADMIN", "RECONCILIATION_MISSING_SETTLEMENT", "ADMIN");
        row.put("admin_allowed", true);
        row.put("admin_mfa_enabled", true);
        row.put("incident_matches", true);
        assertTrue(policy.eligible(row));
        row.put("incident_matches", false);
        assertFalse(policy.eligible(row));
        row.put("incident_matches", true);
        row.put("admin_mfa_enabled", false);
        assertFalse(policy.eligible(row));
        row.put("admin_mfa_enabled", true);
        row.put("role", "CUSTOMER");
        assertFalse(policy.eligible(row));
    }

    @Test void currentOwnerCanReceiveOwnShopBooking() {
        var row = row("OWNER", "CONFIRMED", "OWNER");
        row.put("owns", true);
        assertTrue(policy.eligible(row));
    }

    @Test void transferredOwnerCannotReceive() {
        var row = row("OWNER", "CONFIRMED", "OWNER");
        assertFalse(policy.eligible(row));
    }

    @Test void formerOwnerRoleCannotReceive() {
        var row = row("OWNER", "CONFIRMED", "CUSTOMER");
        row.put("owns", true);
        assertFalse(policy.eligible(row));
    }

    @Test void currentAssignedStaffCanReceive() {
        var row = row("STAFF", "CONFIRMED", "STAFF");
        row.put("assigned", true);
        row.put("member", true);
        assertTrue(policy.eligible(row));
    }

    @Test void inactiveOrForeignStaffCannotReceive() {
        var row = row("STAFF", "CONFIRMED", "STAFF");
        row.put("assigned", true);
        assertFalse(policy.eligible(row));
        row.put("member", true);
        row.put("shop_matches", false);
        assertFalse(policy.eligible(row));
    }

    @Test void formerStaffRoleCannotReceiveDespiteMembership() {
        var row = row("STAFF", "CONFIRMED", "CUSTOMER");
        row.put("assigned", true);
        row.put("member", true);
        assertFalse(policy.eligible(row));
    }

    @Test void previousAssignmentRequiresCurrentShopMembershipAndOnlyReassignment() {
        var row = row("PREVIOUS", "REASSIGNED", "STAFF");
        row.put("member", true);
        assertTrue(policy.eligible(row));
        row.put("member", false);
        assertFalse(policy.eligible(row));
        row.put("member", true);
        row.put("event", "CONFIRMED");
        assertFalse(policy.eligible(row));
    }

    @Test void receptionRequiresCurrentShopAuthorityAndActorRelationship() {
        var row = row("RECEPTION", "CONFIRMED", "STAFF");
        row.put("member", true);
        row.put("reception", true);
        row.put("reception_actor", true);
        assertTrue(policy.eligible(row));
        row.put("reception", false);
        assertFalse(policy.eligible(row));
        row.put("reception", true);
        row.put("reception_actor", false);
        assertFalse(policy.eligible(row));
    }

    @Test void customerMustOwnVisitAndHaveCurrentRole() {
        var row = row("CUSTOMER", "CONFIRMED", "CUSTOMER");
        row.put("booking_customer", true);
        assertTrue(policy.eligible(row));
        row.put("booking_customer", false);
        assertFalse(policy.eligible(row));
        row.put("booking_customer", true);
        row.put("role", "ADMIN");
        assertFalse(policy.eligible(row));
    }

    @Test void disabledOrUnverifiedAccountCannotReceive() {
        var row = row("OWNER", "CONFIRMED", "OWNER");
        row.put("owns", true);
        row.put("account_status", "DISABLED");
        assertFalse(policy.eligible(row));
        row.put("account_status", "ACTIVE");
        row.put("email_verified", false);
        assertFalse(policy.eligible(row));
    }

    @Test void unknownEventAndAdministratorAudienceFailClosed() {
        var row = row("CUSTOMER", "UNKNOWN_EVENT", "CUSTOMER");
        row.put("booking_customer", true);
        assertFalse(policy.eligible(row));
        row.put("audience", "ADMIN");
        row.put("event", "CONFIRMED");
        assertFalse(policy.eligible(row));
    }

    @Test void verifiedPaymentNeedsCapturedEvidenceAndCurrentCustomer() {
        var row=row("CUSTOMER","PAYMENT_VERIFIED","CUSTOMER");
        row.put("booking_customer",true);
        assertFalse(policy.eligible(row));
        row.put("payment_captured",true);
        row.put("amount_paise",49900);
        assertTrue(policy.eligible(row));
        row.put("role","STAFF");
        assertFalse(policy.eligible(row));
    }

    @Test void pendingEmailRequiresUnresolvedPayment() {
        var row=row("CUSTOMER","PAYMENT_PENDING","CUSTOMER");
        row.put("booking_customer",true);
        assertFalse(policy.eligible(row));
        row.put("payment_unresolved",true);
        assertTrue(policy.eligible(row));
    }

    @Test void staleRefundCannotBeDelivered() {
        var row=row("CUSTOMER","REFUND_REVIEW","CUSTOMER");
        row.put("booking_customer",true);
        assertFalse(policy.eligible(row));
        row.put("refund_matches",true);
        assertTrue(policy.eligible(row));
    }

    @Test void administratorFinancialAlertRequiresCurrentAllowlistAndMfa() {
        var row=row("ADMIN","SETTLEMENT_FAILED","ADMIN");
        assertFalse(policy.eligible(row));
        row.put("admin_allowed",true);
        assertFalse(policy.eligible(row));
        row.put("admin_mfa_enabled",true);
        row.put("settlement_matches",true);
        assertTrue(policy.eligible(row));
        row.put("role","CUSTOMER");
        assertFalse(policy.eligible(row));
    }

    @Test void ownerReceiptRequiresBookingPaymentRelationship() {
        var row=row("OWNER","PAYMENT_VERIFIED","OWNER");
        row.put("owns",true);
        row.put("payment_captured",true);
        row.put("amount_paise",49900);
        assertFalse(policy.eligible(row));
        row.put("booking_payment",true);
        assertTrue(policy.eligible(row));
    }

    @Test void reversedSettlementRequiresCurrentStateAndEligibleOwner() {
        var row=row("OWNER","SETTLEMENT_REVERSED","OWNER");
        row.put("owns",true);
        assertFalse(policy.eligible(row));
        row.put("settlement_matches",true);
        assertTrue(policy.eligible(row));
        row.put("role","STAFF");
        assertFalse(policy.eligible(row));
    }

    @Test void disputeLifecycleEmailRequiresCurrentStoredState() {
        var row=row("ADMIN","DISPUTE_WON","ADMIN");
        row.put("admin_allowed",true);
        row.put("admin_mfa_enabled",true);
        row.put("booking_customer",true);
        assertFalse(policy.eligible(row));
        row.put("dispute_matches",true);
        assertTrue(policy.eligible(row));
        row.put("audience","CUSTOMER");
        row.put("role","CUSTOMER");
        assertFalse(policy.eligible(row));
        row.put("audience","ADMIN");
        row.put("role","ADMIN");
        row.put("dispute_matches",false);
        assertFalse(policy.eligible(row));
    }

    @Test void disputeUnderReviewIsAdministratorOnly() {
        var row=row("ADMIN","DISPUTE_UNDER_REVIEW","ADMIN");
        row.put("admin_allowed",true);
        row.put("admin_mfa_enabled",true);
        row.put("dispute_matches",true);
        assertTrue(policy.eligible(row));
        row.put("audience","CUSTOMER");
        row.put("role","CUSTOMER");
        row.put("booking_customer",true);
        assertFalse(policy.eligible(row));
    }

    @Test void staleReminderAndPaymentRequiredDoNotSend() {
        var row = row("CUSTOMER", "REMINDER", "CUSTOMER");
        row.put("booking_customer", true);
        row.put("future", false);
        assertFalse(policy.eligible(row));
        row.put("future", true);
        row.put("opted", false);
        assertFalse(policy.eligible(row));
        row.put("event", "PAYMENT_REQUIRED");
        row.put("state", "CONFIRMED");
        assertFalse(policy.eligible(row));
    }
}

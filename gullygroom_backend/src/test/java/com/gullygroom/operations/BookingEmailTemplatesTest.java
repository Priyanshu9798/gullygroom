package com.gullygroom.operations;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BookingEmailTemplatesTest {
    private final BookingEmailTemplates templates = new BookingEmailTemplates();

    private Map<String, Object> row(String audience, String event) {
        var row = new HashMap<String, Object>();
        row.put("email", "recipient@example.invalid");
        row.put("audience", audience);
        row.put("event", event);
        row.put("visit", UUID.randomUUID());
        row.put("salon", "Salon <b>name</b>");
        row.put("visit_date", "30 Dec 2026");
        row.put("visit_time", "11:30 AM");
        row.put("message", "Salon <b>name</b> · 30 Dec 2026 11:30 IST");
        row.put("services", "Haircut & Beard");
        row.put("minutes", 45);
        return row;
    }

    @Test void requestedAndPaymentRequiredNeverClaimConfirmation() {
        var requested = templates.render(row("CUSTOMER", "REQUESTED"), "https://example.invalid");
        var payment = templates.render(row("CUSTOMER", "PAYMENT_REQUIRED"), "https://example.invalid");
        assertFalse(requested.textBody().contains("Your appointment is confirmed"));
        assertFalse(payment.textBody().contains("Your appointment is confirmed"));
        assertTrue(requested.textBody().contains("not confirmed yet"));
    }

    @Test void confirmationUsesCustomerCopyAndEscapedSalonData() {
        var message = templates.render(row("CUSTOMER", "CONFIRMED"), "https://example.invalid/");
        assertEquals("GullyGroom appointment confirmed", message.subject());
        assertTrue(message.htmlBody().contains("&lt;b&gt;name&lt;/b&gt;"));
        assertTrue(message.textBody().contains("/account/bookings/"));
        assertTrue(message.htmlBody().contains("Haircut &amp; Beard"));
        assertTrue(message.htmlBody().contains("Appointment details"));
        assertTrue(message.textBody().contains("Date: 30 Dec 2026"));
        assertTrue(message.textBody().contains("Booking reference: "));
    }

    @Test void ownerAndStaffReceiveDifferentCopyWithoutFinancialDetails() {
        var owner = templates.render(row("OWNER", "CONFIRMED"), "https://example.invalid");
        var staff = templates.render(row("STAFF", "CONFIRMED"), "https://example.invalid");
        assertTrue(owner.textBody().contains("at your salon"));
        assertTrue(staff.textBody().contains("assigned to you"));
        assertFalse(staff.textBody().toLowerCase().contains("settlement"));
        assertFalse(staff.textBody().toLowerCase().contains("payment captured"));
    }

    @Test void previousAssignmentExcludesCurrentVisitDetails() {
        var message = templates.render(row("PREVIOUS", "REASSIGNED"), "https://example.invalid");
        assertFalse(message.textBody().contains("Salon <b>name</b>"));
        assertFalse(message.htmlBody().contains("Appointment details"));
        assertFalse(message.textBody().contains("/staff/bookings/"));
        assertTrue(message.textBody().contains("/staff/dashboard"));
    }

    @Test void missingVariablesAndUnknownEventsFailClosed() {
        var missing = row("CUSTOMER", "CONFIRMED");
        missing.remove("visit");
        assertThrows(IllegalArgumentException.class,
            () -> templates.render(missing, "https://example.invalid"));
        assertThrows(IllegalArgumentException.class,
            () -> templates.render(row("CUSTOMER", "NOT_REAL"), "https://example.invalid"));
    }

    @Test void unsafeConfiguredSiteCannotBecomeAnActionLink() {
        assertThrows(IllegalArgumentException.class,
            () -> templates.render(row("CUSTOMER", "CONFIRMED"), "javascript:alert(1)"));
    }

    @Test void receiptUsesStoredPaiseAndDoesNotInventPaymentMethod() {
        var row=row("CUSTOMER","PAYMENT_VERIFIED");
        row.put("amount_paise",49900);
        row.put("financial_reference","pay_Test123");
        row.put("financial_time","29 Dec 2026 11:30 AM");
        var receipt=templates.render(row,"https://example.invalid");
        assertEquals("GullyGroom payment receipt",receipt.subject());
        assertTrue(receipt.textBody().contains("INR 499.00"));
        assertTrue(receipt.textBody().contains("pay_Test123"));
        assertFalse(receipt.textBody().contains("Payment method"));
        assertTrue(receipt.htmlBody().contains("background:#FFF4ED"));
    }

    @Test void approvedAndInstantPaymentCopyStayUnconfirmed() {
        var approved=row("CUSTOMER","PAYMENT_REQUIRED");
        approved.put("owner_approved",true);
        approved.put("amount_paise",500);
        approved.put("payment_deadline","30 Dec 2026 11:30 AM");
        var ownerApproved=templates.render(approved,"https://example.invalid");
        assertTrue(ownerApproved.textBody().contains("salon approved your request"));
        assertTrue(ownerApproved.textBody().contains("INR 5.00"));
        assertTrue(ownerApproved.textBody().contains("Payment deadline (IST)"));
        var instant=templates.render(row("CUSTOMER","PAYMENT_REQUIRED"),"https://example.invalid");
        assertTrue(instant.textBody().contains("booking hold"));
        assertFalse(instant.textBody().contains("Your appointment is confirmed"));
    }

    @Test void pendingAndReviewEmailsNeverClaimCompletion() {
        var pending=templates.render(row("CUSTOMER","PAYMENT_PENDING"),"https://example.invalid");
        var review=templates.render(row("CUSTOMER","REFUND_REVIEW"),"https://example.invalid");
        assertFalse(pending.textBody().contains("Payment successful"));
        assertFalse(review.textBody().contains("Your refund has been processed"));
        assertTrue(review.textBody().contains("under review"));
    }

    @Test void administratorAlertHasNoUntrustedActionLink() {
        var alert=templates.render(row("ADMIN","SETTLEMENT_FAILED"),"https://example.invalid");
        assertFalse(alert.textBody().contains("https://example.invalid"));
        assertTrue(alert.textBody().contains("fresh authorization"));
    }
}

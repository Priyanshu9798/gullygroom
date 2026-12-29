package com.gullygroom.operations;

import com.gullygroom.notification.EmailMessage;
import com.gullygroom.notification.GullyGroomEmailTemplates;
import com.gullygroom.notification.GullyGroomEmailTemplates.Detail;
import java.util.ArrayList;
import java.util.Map;
import java.math.BigDecimal;

/** Copy for events already emitted by the booking inbox. This does not create events. */
final class BookingEmailTemplates {
    EmailMessage render(Map<String, Object> row, String trustedSite) {
        String audience = (String) row.get("audience");
        String event = (String) row.get("event");
        Copy copy = copy(event, audience, row);
        String link = switch (audience) {
            case "CUSTOMER" -> "/account/bookings/" + row.get("visit");
            case "OWNER" -> "/owner/bookings/" + row.get("visit");
            case "STAFF" -> "/staff/bookings/" + row.get("visit");
            case "PREVIOUS", "RECEPTION" -> "/staff/dashboard";
            case "ADMIN" -> null;
            default -> throw new IllegalArgumentException("Unsupported booking audience");
        };
        String body = copy.body();
        var details = new ArrayList<Detail>();
        if ("ADMIN".equals(audience)) {
            body += "\nSign in to the administrator finance dashboard to investigate. Financial actions require fresh authorization.";
            details.add(new Detail("Booking reference", required(row, "visit")));
            details.add(new Detail("Exception", event.replace('_',' ')));
            if (row.get("financial_reference") != null)
                details.add(new Detail("Financial reference", row.get("financial_reference").toString()));
        } else if ("PREVIOUS".equals(audience) || "RECEPTION".equals(audience)) {
            body += "\nSign in to see your current salon schedule.";
        } else {
            details.add(new Detail("Salon", required(row, "salon")));
            Object services = row.get("services");
            if (services != null && !services.toString().isBlank())
                details.add(new Detail("Services", services.toString()));
            details.add(new Detail("Date", required(row, "visit_date")));
            details.add(new Detail("Time (IST)", required(row, "visit_time")));
            Object minutes = row.get("minutes");
            if (minutes != null) details.add(new Detail("Duration", minutes + " minutes"));
            details.add(new Detail("Booking reference", required(row, "visit")));
            if ("PAYMENT_REQUIRED".equals(event) && row.get("amount_paise") instanceof Number due)
                details.add(new Detail("Amount due", "INR " + BigDecimal.valueOf(due.longValue(),2).toPlainString()));
            if (("CUSTOMER".equals(audience) || "OWNER".equals(audience)) &&
                row.get("amount_paise") instanceof Number amount && amount.longValue()>0 &&
                (event.equals("PAYMENT_VERIFIED") || event.startsWith("REFUND_"))) {
                details.add(new Detail(event.equals("PAYMENT_VERIFIED") ? "Amount paid" : "Refund amount",
                    "INR " + BigDecimal.valueOf(amount.longValue(),2).toPlainString()));
            }
            if ("PAYMENT_VERIFIED".equals(event) && row.get("financial_reference") != null)
                details.add(new Detail("Payment reference", row.get("financial_reference").toString()));
            if ("PAYMENT_VERIFIED".equals(event) && row.get("financial_time") != null)
                details.add(new Detail("Verified at (IST)", row.get("financial_time").toString()));
            if ("PAYMENT_REQUIRED".equals(event) && row.get("payment_deadline") != null)
                details.add(new Detail("Payment deadline (IST)",row.get("payment_deadline").toString()));
        }
        String origin = trustedSite == null ? "" : trustedSite.replaceAll("/+$", "");
        return GullyGroomEmailTemplates.message(
            required(row, "email"), copy.subject(), copy.heading(),
            "Grooming close to home.", body, "Appointment details", details,
            link == null ? null : "Open GullyGroom", link == null ? null : origin + link);
    }

    private static String required(Map<String, Object> row, String key) {
        Object value = row.get(key);
        if (value == null || value.toString().isBlank())
            throw new IllegalArgumentException("Missing booking template variable: " + key);
        return value.toString();
    }

    private static Copy copy(String event, String audience, Map<String, Object> row) {
        if (event == null || audience == null) throw new IllegalArgumentException("Missing booking event");
        if ("PREVIOUS".equals(audience) && "REASSIGNED".equals(event))
            return new Copy("GullyGroom appointment reassigned", "An assignment changed",
                "An appointment previously assigned to you has moved to another barber.");
        if ("RECEPTION".equals(audience) && "CONFIRMED".equals(event))
            return new Copy("GullyGroom walk-in appointment confirmed", "Walk-in confirmed",
                "The walk-in appointment you recorded has been confirmed.");
        return switch (event) {
            case "RECONCILIATION_MISSING_SETTLEMENT" -> new Copy(
                "GullyGroom settlement reconciliation alert", "Settlement record needs review",
                "A completed booking has no settlement record after the reconciliation grace period. Review its current financial state before taking action.");
            case "REQUESTED" -> new Copy("GullyGroom appointment request", "Request received",
                audience.equals("OWNER") ? "A customer requested an appointment at your salon." :
                    "Your appointment request has been sent to the salon. It is not confirmed yet.");
            case "APPROVED" -> new Copy("GullyGroom request approved", "Your request was approved",
                "The salon approved your request. Follow the current payment instructions in your account.");
            case "PAYMENT_REQUIRED" -> new Copy("GullyGroom payment required", "Complete your payment",
                Boolean.TRUE.equals(row.get("owner_approved")) ?
                    "The salon approved your request. Payment is required before the appointment can be confirmed. Review the amount and deadline in your account." :
                    "Your booking hold is awaiting payment. Complete payment before the displayed deadline to confirm it.");
            case "PAYMENT_FAILED" -> new Copy("GullyGroom payment update", "Payment was not completed",
                "Review the current appointment and payment status in your account before trying again.");
            case "PAYMENT_VERIFIED" -> new Copy(audience.equals("OWNER") ? "GullyGroom salon payment update" :
                "GullyGroom payment receipt", audience.equals("OWNER") ? "Salon payment verified" : "Payment successful",
                audience.equals("OWNER") ?
                    "A customer payment for your salon has been verified. Review the current booking status." :
                    "Your payment has been verified. Review your current appointment status in your account.");
            case "PAYMENT_PENDING" -> new Copy(audience.equals("ADMIN") ? "GullyGroom unresolved payment alert" :
                "GullyGroom payment verification update", audience.equals("ADMIN") ?
                "Payment verification needs review" : "We're verifying your payment",
                audience.equals("ADMIN") ?
                    "A customer payment remains unresolved after the verification threshold. Investigate its current authoritative status." :
                    "Check its status before attempting another payment. We will update your account when the outcome is known.");
            case "REFUND_QUEUED" -> new Copy("GullyGroom refund request", "Refund requested",
                "A refund request has been recorded. The money has not yet been returned.");
            case "REFUND_PENDING" -> new Copy("GullyGroom refund update", "Refund processing",
                audience.equals("CUSTOMER") ? "Your refund is being processed. Check your account for the latest status." :
                    "A salon booking refund is being processed. Check your authorized account for its latest status.");
            case "REFUND_REVIEW" -> new Copy("GullyGroom refund under review", "Refund under review",
                "The provider outcome is uncertain. Our team must reconcile it before another refund request.");
            case "DISPUTE_OPEN" -> new Copy("GullyGroom payment dispute", "Payment dispute opened",
                "A dispute related to this payment was opened. Review the current status in your authorized account.");
            case "DISPUTE_ACTION_REQUIRED" -> new Copy("GullyGroom payment dispute update", "Payment dispute needs attention",
                "A dispute requires review. Sign in to see your authorized next steps.");
            case "DISPUTE_UNDER_REVIEW" -> new Copy("GullyGroom payment dispute update", "Payment dispute under review",
                "The dispute is recorded as under review. Check its current status in your authorized account.");
            case "DISPUTE_WON" -> new Copy("GullyGroom payment dispute update", "Payment dispute status updated",
                "The dispute is recorded as won. This message does not confirm a refund or settlement. Check your authorized account for current financial status.");
            case "DISPUTE_LOST" -> new Copy("GullyGroom payment dispute update", "Payment dispute status updated",
                "The dispute is recorded as lost. This message does not confirm a refund or settlement. Check your authorized account for current financial status.");
            case "DISPUTE_CLOSED" -> new Copy("GullyGroom payment dispute update", "Payment dispute closed",
                "The dispute is recorded as closed. This message does not confirm a refund or settlement. Check your authorized account for current financial status.");
            case "SETTLEMENT_FAILED" -> new Copy("GullyGroom settlement exception", "Settlement needs attention",
                "A settlement for this salon did not complete. Review the current status in your authorized account.");
            case "SETTLEMENT_REVERSED" -> new Copy("GullyGroom settlement reversal", "Settlement reversed",
                "A settlement for this salon was reversed. Review the current status in your authorized account.");
            case "CONFIRMED" -> new Copy("GullyGroom appointment confirmed",
                audience.equals("CUSTOMER") ? "Your appointment is confirmed" : "Appointment confirmed",
                audience.equals("CUSTOMER") ? "Your appointment is confirmed." :
                    audience.equals("OWNER") ? "A customer appointment at your salon is confirmed." :
                    "An appointment assigned to you is confirmed.");
            case "CANCELLED" -> new Copy("GullyGroom appointment cancelled", "Appointment cancelled",
                "This appointment has been cancelled. Check your account for its current status.");
            case "DECLINED" -> new Copy("GullyGroom request declined", "Request declined",
                "The salon could not accept this request. Check your account for available next steps.");
            case "RESCHEDULED" -> new Copy("GullyGroom appointment rescheduled", "Appointment time changed",
                "The appointment time changed. Review the current schedule in your account.");
            case "PROPOSED" -> new Copy("GullyGroom new time proposed", "A new time was proposed",
                "The salon proposed a new appointment time. Review it in your account.");
            case "REASSIGNED" -> new Copy("GullyGroom barber assignment changed", "Barber assignment changed",
                "The barber assignment changed. Review the current appointment details in your account.");
            case "REMINDER" -> new Copy("GullyGroom appointment reminder",
                audience.equals("CUSTOMER") ? "Your appointment is coming up" : "Upcoming appointment",
                "This is a reminder for an upcoming appointment.");
            case "CHECKED_IN" -> new Copy("GullyGroom customer checked in", "Customer checked in",
                "The customer checked in for this appointment.");
            case "DONE" -> new Copy("GullyGroom visit completed", "Your visit is complete",
                "Your salon visit was completed. Thank you for choosing GullyGroom.");
            case "REFUND_PROCESSED" -> new Copy("GullyGroom refund processed", "Refund processed",
                audience.equals("CUSTOMER") ?
                    "Your refund has been processed. Your bank or payment method may need additional time to show it." :
                    "A salon booking refund has been processed. Review your authorized account for the current financial status.");
            case "REFUND_FAILED" -> new Copy("GullyGroom refund needs attention", "Refund needs attention",
                audience.equals("CUSTOMER") ? "A refund for your appointment needs attention. Check its latest status in your account." :
                    "A refund associated with your salon needs attention. Check your authorized account.");
            case "EXPIRED" -> new Copy("GullyGroom reservation expired", "Reservation expired",
                "The reservation expired. Review your account before choosing another time.");
            default -> throw new IllegalArgumentException("Unsupported booking event");
        };
    }

    private record Copy(String subject, String heading, String body) {}
}

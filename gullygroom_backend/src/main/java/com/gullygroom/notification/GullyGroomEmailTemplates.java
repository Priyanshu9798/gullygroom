package com.gullygroom.notification;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import org.springframework.web.util.HtmlUtils;

/** Shared presentation for existing transactional mail. */
public final class GullyGroomEmailTemplates {
    private GullyGroomEmailTemplates() {}

    public record Detail(String label, String value) {}

    /** Transactional invitation email. The code is shown only in this email, never in its link. */
    public static EmailMessage staffInvitation(String to,String salon,String code,String actionUrl,
            String otpExpiry,String invitationExpiry,boolean replacement) {
        cleanHeader(to);
        cleanHeader(salon);
        safeActionUrl(actionUrl);
        if (code==null || !code.matches("[0-9]{6}")) throw new IllegalArgumentException("Invalid invitation code");
        String heading=replacement ? "Your new invitation code" : "You're invited to join the team!";
        String lead=replacement ? "A new code was requested. Previous codes no longer work." :
            salon + " has invited you to join its grooming team on GullyGroom.";
        StringBuilder cells=new StringBuilder();
        for (char digit:code.toCharArray()) cells.append("<td align=\"center\" style=\"width:16%;border:1px solid #E8E2DC;border-radius:6px;background:#FFFFFF;padding:12px 0;color:#C43F0C;font-size:23px;font-weight:700\">")
            .append(digit).append("</td>");
        String html="""
            <!doctype html><html lang="en"><head><meta name="viewport" content="width=device-width, initial-scale=1"></head>
            <body style="margin:0;background:#FAF7F3;color:#242424;font-family:Arial,Helvetica,sans-serif">
            <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="background:#FAF7F3;padding:20px 8px"><tr><td align="center">
            <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="max-width:600px;background:#FFFFFF;border:1px solid #E8E2DC;border-radius:12px">
            <tr><td style="padding:24px 28px;border-bottom:1px solid #E8E2DC;font-size:20px;font-weight:700"><span style="color:#C43F0C">&#9986;</span> Gully<span style="color:#C43F0C">Groom</span></td></tr>
            <tr><td align="center" style="padding:28px 28px 14px"><div style="color:#C43F0C;font-size:26px" aria-hidden="true">&#9823;</div><h1 style="font-size:23px;line-height:1.3;margin:10px 0">%s</h1><p style="color:#565656;font-size:14px">%s</p></td></tr>
            <tr><td style="padding:0 28px 12px"><table role="presentation" width="100%%" cellpadding="5" cellspacing="0" style="background:#FFF4ED;border-radius:10px;padding:12px"><tr><td colspan="6" align="center" style="color:#565656;font-size:12px">YOUR INVITATION CODE</td></tr><tr>%s</tr><tr><td colspan="6" align="center" style="color:#565656;font-size:12px">Enter this code to accept your invitation.</td></tr></table></td></tr>
            <tr><td style="padding:0 28px 12px;font-size:13px;line-height:1.8">Salon: <strong>%s</strong><br>Invited role: <strong>Staff</strong><br>Code expires: %s<br>Invitation expires: %s</td></tr>
            <tr><td style="padding:0 28px 14px"><a href="%s" style="display:block;background:#C43F0C;color:#FFFFFF;text-align:center;text-decoration:none;padding:14px;border-radius:7px;font-weight:700">Accept invitation</a></td></tr>
            <tr><td style="padding:0 28px 20px;font-size:12px;color:#565656">Sign in with the invited verified email. The code is valid for 10 minutes, subject to the 48-hour invitation expiry. Do not share it. Ignore this email if unexpected.</td></tr>
            <tr><td style="padding:18px 28px 22px;border-top:1px solid #E8E2DC;text-align:center;color:#C43F0C;font-size:14px;font-weight:700">Your style. Your gully.</td></tr>
            </table></td></tr></table></body></html>
            """.formatted(escape(heading),escape(lead),cells,escape(salon),escape(otpExpiry),
                escape(invitationExpiry),escape(actionUrl));
        String plain=heading+"\n\n"+lead+"\n\nInvitation code: "+code+"\nSalon: "+salon+
            "\nInvited role: Staff\nCode expires: "+otpExpiry+"\nInvitation expires: "+invitationExpiry+
            "\n\nAccept invitation: "+actionUrl+
            "\nSign in with the invited verified email. The code is valid for 10 minutes, subject to the 48-hour invitation expiry. Do not share it. Ignore this email if unexpected.\n\nYour style. Your gully.";
        return new EmailMessage(to,"GullyGroom staff invitation",html,plain);
    }

    public static EmailMessage promotional(String to, String subject, String heading,
            String subtitle, String body, List<Detail> details, String actionLabel,
            String actionUrl, String preferencesUrl, String unsubscribeUrl) {
        safeActionUrl(preferencesUrl);
        safeActionUrl(unsubscribeUrl);
        EmailMessage base = message(to, subject, heading, subtitle, body, "Offer details",
            details, actionLabel, actionUrl);
        String footer = "<p style=\"text-align:center;color:#565656;font-size:12px\">" +
            "You are receiving this because you opted in to promotional emails.<br>" +
            "<a href=\"" + escape(preferencesUrl) + "\">Manage preferences</a> &middot; " +
            "<a href=\"" + escape(unsubscribeUrl) + "\">Unsubscribe</a></p>";
        String html = base.htmlBody().replace("</body></html>", footer + "</body></html>");
        String text = base.textBody() + "\n\nYou are receiving this because you opted in to promotional emails." +
            "\nManage preferences: " + preferencesUrl + "\nUnsubscribe: " + unsubscribeUrl;
        return new EmailMessage(to, subject, html, text);
    }

    public static EmailMessage message(String to, String subject, String heading, String body,
                                       String actionLabel, String actionUrl) {
        return message(to, subject, heading, null, body, null, List.of(), actionLabel, actionUrl);
    }

    public static EmailMessage message(String to, String subject, String heading, String subtitle,
                                       String body, String detailHeading, List<Detail> details,
                                       String actionLabel, String actionUrl) {
        cleanHeader(to);
        cleanHeader(subject);
        if (heading == null || heading.isBlank() || body == null || body.isBlank() || details == null)
            throw new IllegalArgumentException("Email content is required");
        if ((actionLabel == null) != (actionUrl == null))
            throw new IllegalArgumentException("Email action is incomplete");
        if (actionUrl != null) safeActionUrl(actionUrl);

        StringBuilder rows = new StringBuilder();
        StringBuilder detailText = new StringBuilder();
        for (Detail detail : details) {
            if (detail == null || detail.label() == null || detail.value() == null) continue;
            rows.append("<tr><td style=\"padding:5px 0;color:#565656\">").append(escape(detail.label()))
                .append("</td><td align=\"right\" style=\"padding:5px 0;font-weight:600\">")
                .append(escape(detail.value())).append("</td></tr>");
            detailText.append(detail.label()).append(": ").append(detail.value()).append('\n');
        }
        String detailHtml = rows.isEmpty() ? "" :
            "<tr><td style=\"padding:10px 28px 20px\"><table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:#FFF4ED;border-radius:10px;padding:12px;font-size:13px\">" +
            "<tr><td colspan=\"2\" style=\"padding:4px 0 12px;border-bottom:1px solid #E8E2DC;font-weight:700\">" +
            escape(detailHeading == null ? "Details" : detailHeading) + "</td></tr>" + rows + "</table></td></tr>";
        String action = actionUrl == null ? "" :
            "<tr><td style=\"padding:0 28px 20px\"><a href=\"" + escape(actionUrl) +
            "\" style=\"display:block;background:#C43F0C;color:#FFFFFF;text-align:center;text-decoration:none;padding:14px 18px;border-radius:7px;font-weight:700\">" +
            escape(actionLabel) + "</a></td></tr>";
        String html = """
            <!doctype html><html lang="en"><head><meta name="viewport" content="width=device-width, initial-scale=1"></head>
            <body style="margin:0;background:#FAF7F3;color:#242424;font-family:Arial,Helvetica,sans-serif">
            <div style="display:none;max-height:0;overflow:hidden;opacity:0">%s</div>
            <table role="presentation" cellpadding="0" cellspacing="0" width="100%%" style="background:#FAF7F3;padding:20px 8px"><tr><td align="center">
            <table role="presentation" cellpadding="0" cellspacing="0" width="100%%" style="max-width:600px;background:#FFFFFF;border:1px solid #E8E2DC;border-radius:12px">
            <tr><td style="padding:24px 28px;border-bottom:1px solid #E8E2DC;font-size:20px;font-weight:700"><span style="color:#C43F0C">&#9986;</span> Gully<span style="color:#C43F0C">Groom</span></td></tr>
            <tr><td align="center" style="padding:28px 28px 20px"><div style="font-size:27px;color:#C43F0C" aria-hidden="true">&#9986;</div><h1 style="margin:10px 0 0;font-size:24px;line-height:1.3">%s</h1>%s</td></tr>
            <tr><td style="padding:0 28px 14px;font-size:15px;line-height:1.6">%s</td></tr>
            %s%s
            <tr><td style="padding:18px 28px 4px;border-top:1px solid #E8E2DC;text-align:center;color:#C43F0C;font-size:14px;font-weight:700">Your style. Your gully.</td></tr>
            <tr><td style="padding:0 28px 22px;text-align:center;color:#565656;font-size:12px">GullyGroom &middot; Grooming close to home</td></tr>
            </table></td></tr></table></body></html>
            """.formatted(escape(heading), escape(heading),
                subtitle == null ? "" : "<p style=\"margin:10px 0 0;color:#565656;font-size:14px\">" + escape(subtitle) + "</p>",
                escape(body).replace("\n", "<br>"), detailHtml, action);
        String text = heading + (subtitle == null ? "" : "\n" + subtitle) + "\n\n" + body +
            (detailText.isEmpty() ? "" : "\n\n" + (detailHeading == null ? "Details" : detailHeading) + "\n" + detailText) +
            (actionUrl == null ? "" : "\n\n" + actionLabel + ": " + actionUrl) +
            "\n\nYour style. Your gully.\nGullyGroom - Grooming close to home";
        return new EmailMessage(to, subject, html, text);
    }

    private static String escape(String value) { return HtmlUtils.htmlEscape(value); }

    private static void cleanHeader(String value) {
        if (value == null || value.isBlank() || value.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid email header");
    }

    private static void safeActionUrl(String value) {
        URI uri;
        try { uri = URI.create(value); }
        catch (IllegalArgumentException invalid) { throw new IllegalArgumentException("Invalid email action URL", invalid); }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        boolean loopback = host.equals("localhost") || host.equals("127.0.0.1") || host.equals("[::1]");
        if (host.isBlank() || uri.getUserInfo() != null || uri.getFragment() != null ||
            !(scheme.equals("https") || (scheme.equals("http") && loopback)))
            throw new IllegalArgumentException("Unsafe email action URL");
    }
}

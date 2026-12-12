package com.gullygroom.notification;

/**
 * Provider-independent email delivery SPI (Brevo, Resend, Zoho ZeptoMail, Amazon SES).
 */
public interface EmailSender {

    DeliveryResult send(EmailMessage message);
}

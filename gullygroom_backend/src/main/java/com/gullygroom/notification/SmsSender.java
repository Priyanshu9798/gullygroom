package com.gullygroom.notification;

/**
 * Provider-independent SMS delivery SPI (MSG91, Fast2SMS, Twilio, 2Factor).
 */
public interface SmsSender {

    DeliveryResult send(SmsMessage message);
}

package com.efactory.hub.notification;

import com.efactory.hub.notification.internal.EmailChannel;
import com.efactory.hub.notification.internal.OutgoingEmail;
import com.efactory.hub.notification.internal.OutgoingSms;
import com.efactory.hub.notification.internal.SmsChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Sends email and SMS through the configured channels (fakes until providers are named, D-06).
 * Other modules call this directly; the Notification module depends on no other module.
 * Template-based messages arrive with ST-04.1.
 */
@Service
public class NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(NotificationSender.class);

    private final EmailChannel email;
    private final SmsChannel sms;

    NotificationSender(EmailChannel email, SmsChannel sms) {
        this.email = email;
        this.sms = sms;
    }

    public void send(EmailMessage message) {
        email.send(new OutgoingEmail(message.to(), message.subject(), message.body()));
    }

    /**
     * Sends an SMS, or skips it when an alert would go to an unverified mobile (FR-NT-04).
     *
     * @return true if the message was handed to the SMS channel
     */
    public boolean send(SmsMessage message) {
        if (message.kind() != SmsMessage.Kind.OTP && !message.mobileVerified()) {
            log.info("SMS alert not sent: mobile not verified (FR-NT-04)");
            return false;
        }
        sms.send(new OutgoingSms(message.toMobile(), message.text()));
        return true;
    }
}

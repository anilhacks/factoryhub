package com.efactory.hub.notification.internal;

/** One email ready to hand to the email provider. */
public record OutgoingEmail(String to, String subject, String body) {
}

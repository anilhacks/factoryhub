package com.efactory.hub.notification;

/** An email to send. */
public record EmailMessage(String to, String subject, String body) {
}

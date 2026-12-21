package com.efactory.hub.notification.internal;

/**
 * Sends SMS through the configured provider ({@code factoryhub.notification.sms.provider}).
 * Only {@code fake} exists until factoryHub names a provider.
 */
public interface SmsChannel {

    void send(OutgoingSms sms);
}

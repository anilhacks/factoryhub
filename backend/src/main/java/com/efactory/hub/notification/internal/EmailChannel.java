package com.efactory.hub.notification.internal;

/**
 * Sends email through the configured provider ({@code factoryhub.notification.email.provider}).
 * Only {@code fake} exists until factoryHub names a provider.
 */
public interface EmailChannel {

    void send(OutgoingEmail email);
}

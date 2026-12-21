/**
 * Notification module. Email, SMS, WhatsApp and in-app messages from templates, user preferences.
 * <p>
 * PostgreSQL schema: notify. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Notification")
package com.efactory.hub.notification;

import org.springframework.modulith.ApplicationModule;

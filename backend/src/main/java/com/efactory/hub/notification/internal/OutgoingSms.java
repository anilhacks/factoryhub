package com.efactory.hub.notification.internal;

/**
 * One SMS ready to hand to the SMS provider. The caller must already have checked that
 * {@code toMobile} is a verified number (FR-NT-04); OTP messages are the only exception,
 * because they are how the number gets verified.
 */
public record OutgoingSms(String toMobile, String text) {
}

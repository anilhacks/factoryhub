package com.efactory.hub.notification;

/**
 * An SMS to send.
 *
 * @param toMobile       E.164 number
 * @param text           message text
 * @param kind           OTP messages verify the number, so they may go to an unverified number;
 *                       every other kind requires {@code mobileVerified} (FR-NT-04)
 * @param mobileVerified whether the recipient's number has been verified by OTP
 */
public record SmsMessage(String toMobile, String text, Kind kind, boolean mobileVerified) {

    public enum Kind {
        OTP,
        ALERT
    }
}

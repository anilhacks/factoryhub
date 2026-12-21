package com.efactory.hub.iam.link;

/** Stored statuses; EXPIRED is worked out on read from the expiry time. */
public enum InvitationStatus {
    SENT,
    OPENED,
    REGISTERED,
    CANCELLED,
    EXPIRED
}

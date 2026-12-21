package com.efactory.hub.iam.account;

public enum AccountStatus {
    /** Staff account created by an admin; the person has not set a password yet. */
    INVITED,
    /** Customer or vendor signed up but has not entered the first OTP yet. */
    PENDING_VERIFICATION,
    ACTIVE,
    DEACTIVATED
}

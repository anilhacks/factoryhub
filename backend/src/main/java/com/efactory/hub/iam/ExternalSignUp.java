package com.efactory.hub.iam;

import java.util.UUID;

/**
 * Account details for a customer or vendor user signing up from a registration link.
 *
 * @param tenantId    the customer or vendor just created for this sign-up
 * @param displayName contact person's name
 * @param mobile      E.164 mobile number
 * @param password    chosen password (checked against the password rule, D-14)
 * @param otpChannel  where to send the verification code (D-03)
 */
public record ExternalSignUp(UUID tenantId, String displayName, String mobile, String password,
        OtpChannel otpChannel) {

    @Override
    public String toString() {
        return "ExternalSignUp[tenantId=" + tenantId + ", displayName=" + displayName + ", otpChannel=" + otpChannel + "]";
    }
}

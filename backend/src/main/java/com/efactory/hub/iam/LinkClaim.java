package com.efactory.hub.iam;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/**
 * A valid, unused registration link presented at sign-up.
 *
 * @param linkId       the link
 * @param audience     CUSTOMER or VENDOR
 * @param email        the verified email the link was sent to; the account is created for this email
 * @param invitationId the invitation behind the link, or null for self-registration
 * @param invitedBy    the factoryHub user who sent the invitation, or null
 * @param prefill      details entered by the inviter, or null
 */
public record LinkClaim(UUID linkId, Audience audience, String email, UUID invitationId, UUID invitedBy,
        Prefill prefill) {

    public boolean invited() {
        return invitationId != null;
    }

    /** Details the inviter entered; shown pre-filled on the sign-up form. */
    @Schema(requiredProperties = {"companyName", "contactName"})
    public record Prefill(String companyName, String contactName, String mobile, String gstin) {
    }
}

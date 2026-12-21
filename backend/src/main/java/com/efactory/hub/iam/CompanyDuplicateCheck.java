package com.efactory.hub.iam;

import java.util.Optional;

/**
 * Implemented by the Customer and Vendor modules so invitations can be checked for duplicates
 * before they are sent (FR-CO-01a, FR-VO-01a) without Identity &amp; access depending on them.
 */
public interface CompanyDuplicateCheck {

    /** The audience this check covers: CUSTOMER or VENDOR. */
    Audience audience();

    /**
     * Looks for an existing company that matches.
     *
     * @param companyName company name as entered
     * @param mobile      E.164 mobile, or null
     * @param gstin       GSTIN, or null
     */
    Optional<Finding> find(String companyName, String mobile, String gstin);

    /**
     * @param exact  true when the match is certain (same GSTIN or mobile): the action is blocked;
     *               false when it is only likely (similar name): the record is flagged for review
     * @param reason short explanation for back office users
     */
    record Finding(boolean exact, String reason) {
    }
}

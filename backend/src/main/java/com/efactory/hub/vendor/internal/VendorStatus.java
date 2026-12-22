package com.efactory.hub.vendor.internal;

/**
 * Vendor lifecycle (requirements 5.1, plus Rejected at desk screening, D-26). Changes only through the
 * actions in {@code workflows.yml} (workflow vendor-onboarding).
 */
public enum VendorStatus {
    APPLIED,
    DOCUMENTS_INCOMPLETE,
    DESK_SCREENED,
    SITE_VISIT_SCHEDULED,
    LOCATION_VERIFIED,
    LOCATION_FLAGGED,
    REJECTED,
    PRE_QUALIFIED,
    TECHNICAL_AUDIT,
    CAPA_REQUESTED,
    TECHNICALLY_APPROVED,
    COMMERCIALS_AGREED,
    AGREEMENTS_SIGNED,
    AGREEMENT_ON_HOLD,
    ACTIVE,
    PILOT_ORDER,
    APPROVED_ACTIVE_VENDOR,
    SUSPENDED,
    BLACKLISTED
}

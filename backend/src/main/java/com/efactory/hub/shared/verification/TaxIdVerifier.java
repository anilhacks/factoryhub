package com.efactory.hub.shared.verification;

/**
 * Checks customer and vendor tax IDs against the government-backed verification service
 * (requirements 9.2, ST-27.1). Used by Customer KYC (FR-CO-03) and Vendor desk screening (FR-VO-03).
 * <p>
 * The provider is not chosen yet: with {@code factoryhub.verification.tax-id.provider=fake} the
 * {@link FakeTaxIdVerifier} stands in. Callers depend only on this interface.
 */
public interface TaxIdVerifier {

    TaxIdResult verifyGstin(String gstin);

    TaxIdResult verifyPan(String pan);

    /**
     * Result of one lookup.
     *
     * @param taxId     the ID that was checked, upper-cased and trimmed
     * @param status    outcome of the check
     * @param legalName legal name registered against the ID, when found
     */
    record TaxIdResult(String taxId, Status status, String legalName) {
    }

    enum Status {
        /** Registered and active. */
        ACTIVE,
        /** Registered but cancelled, suspended or otherwise not active. */
        INACTIVE,
        /** Well-formed but not registered. */
        NOT_FOUND,
        /** Wrong shape or wrong GSTIN check character; no lookup made. */
        INVALID_FORMAT
    }
}

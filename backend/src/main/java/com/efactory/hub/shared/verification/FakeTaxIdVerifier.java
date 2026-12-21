package com.efactory.hub.shared.verification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Stand-in for the GSTIN/PAN verification provider until one is chosen. Format and GSTIN check
 * character are checked for real; the "lookup" is decided by the four digits of the PAN:
 * <ul>
 *   <li>{@code 0000}: NOT_FOUND</li>
 *   <li>{@code 9999}: INACTIVE</li>
 *   <li>anything else: ACTIVE, legal name {@code TEST COMPANY <PAN>}, so a GSTIN and the PAN inside it
 *       return the same name (needed for the name match in FR-CO-03)</li>
 * </ul>
 * Test numbers are listed in the README. Never makes a network call.
 */
@Component
@ConditionalOnProperty(name = "factoryhub.verification.tax-id.provider", havingValue = "fake")
class FakeTaxIdVerifier implements TaxIdVerifier {

    private static final Logger log = LoggerFactory.getLogger(FakeTaxIdVerifier.class);

    FakeTaxIdVerifier() {
        log.warn("Using the FAKE GSTIN/PAN verifier: results are made up. Configure a real provider before go-live.");
    }

    @Override
    public TaxIdResult verifyGstin(String gstin) {
        return check(gstin, TaxIdFormats::isValidGstin, TaxIdFormats::panOfGstin);
    }

    @Override
    public TaxIdResult verifyPan(String pan) {
        return check(pan, TaxIdFormats::isValidPan, value -> value);
    }

    private static TaxIdResult check(String raw, Predicate<String> format,
            Function<String, String> panOf) {
        String id = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!format.test(id)) {
            return new TaxIdResult(id, Status.INVALID_FORMAT, null);
        }
        String pan = panOf.apply(id);
        String digits = pan.substring(5, 9);
        return switch (digits) {
            case "0000" -> new TaxIdResult(id, Status.NOT_FOUND, null);
            case "9999" -> new TaxIdResult(id, Status.INACTIVE, "TEST COMPANY " + pan);
            default -> new TaxIdResult(id, Status.ACTIVE, "TEST COMPANY " + pan);
        };
    }
}

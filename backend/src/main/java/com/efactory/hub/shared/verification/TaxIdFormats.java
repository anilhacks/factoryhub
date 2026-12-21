package com.efactory.hub.shared.verification;

import java.util.regex.Pattern;

/** Format rules for Indian tax IDs, used by every verifier (real or fake) before any lookup. */
public final class TaxIdFormats {

    private static final String BASE36 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    /** PAN: 5 letters, 4 digits, 1 letter; the 4th letter is the holder type (C = company, P = person, ...). */
    private static final Pattern PAN = Pattern.compile("[A-Z]{3}[ABCFGHJLPT][A-Z][0-9]{4}[A-Z]");

    /** GSTIN: 2-digit state code, PAN, entity number, 'Z', check character. */
    private static final Pattern GSTIN = Pattern.compile("[0-9]{2}[A-Z]{3}[ABCFGHJLPT][A-Z][0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]");

    private TaxIdFormats() {
    }

    public static boolean isValidPan(String pan) {
        return pan != null && PAN.matcher(pan).matches();
    }

    /** True if the GSTIN has the right shape and its 15th character is the correct check character. */
    public static boolean isValidGstin(String gstin) {
        return gstin != null && GSTIN.matcher(gstin).matches() && gstin.charAt(14) == gstinCheckCharacter(gstin);
    }

    /** The PAN embedded in a GSTIN (characters 3 to 12). */
    public static String panOfGstin(String gstin) {
        return gstin.substring(2, 12);
    }

    /** GSTN check character over the first 14 characters (base-36, weights alternating 1 and 2). */
    static char gstinCheckCharacter(String gstin) {
        int sum = 0;
        for (int i = 0; i < 14; i++) {
            int product = BASE36.indexOf(gstin.charAt(i)) * (i % 2 == 0 ? 1 : 2);
            sum += product / 36 + product % 36;
        }
        return BASE36.charAt((36 - sum % 36) % 36);
    }
}

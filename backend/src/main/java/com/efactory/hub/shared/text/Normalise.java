package com.efactory.hub.shared.text;

import com.efactory.hub.shared.web.BusinessException;
import org.springframework.http.HttpStatus;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Normalisation used for storage and duplicate checks (ST-06.2). */
public final class Normalise {

    private static final Pattern INDIAN_MOBILE = Pattern.compile("[6-9][0-9]{9}");
    private static final Set<String> COMPANY_SUFFIXES = Set.of(
            "pvt", "private", "ltd", "limited", "llp", "inc", "co", "company", "corporation", "corp", "the", "and");

    private Normalise() {
    }

    /** Email addresses are compared case-insensitively and stored trimmed and lower-cased. */
    public static String email(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Indian mobile numbers in E.164: accepts {@code 9876543210}, {@code 09876543210}, {@code +91 98765 43210}.
     *
     * @throws BusinessException {@code MOBILE_INVALID} if it is not a valid Indian mobile number
     */
    public static String indianMobile(String mobile) {
        String digits = mobile == null ? "" : mobile.replaceAll("[\\s()-]", "");
        if (digits.startsWith("+91")) {
            digits = digits.substring(3);
        } else if (digits.startsWith("0") && digits.length() == 11) {
            digits = digits.substring(1);
        } else if (digits.startsWith("91") && digits.length() == 12) {
            digits = digits.substring(2);
        }
        if (!INDIAN_MOBILE.matcher(digits).matches()) {
            throw new BusinessException("MOBILE_INVALID", HttpStatus.BAD_REQUEST,
                    "Enter a 10-digit Indian mobile number");
        }
        return "+91" + digits;
    }

    /**
     * Key for spotting the same company written differently: lower-case letters and digits only,
     * without common suffixes such as "Pvt Ltd". "Acme Engineering Pvt. Ltd." and "ACME engineering"
     * give the same key.
     */
    public static String companyKey(String companyName) {
        String[] words = companyName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").trim().split("\\s+");
        StringBuilder key = new StringBuilder();
        for (String word : words) {
            if (!COMPANY_SUFFIXES.contains(word)) {
                key.append(word);
            }
        }
        return key.isEmpty() ? companyName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "") : key.toString();
    }

    /** Masks a destination for display: {@code a****@example.com}, {@code +91******3210}. */
    public static String mask(String destination) {
        if (destination == null) {
            return null;
        }
        int at = destination.indexOf('@');
        if (at > 0) {
            return destination.charAt(0) + "****" + destination.substring(at);
        }
        if (destination.length() > 4) {
            return destination.substring(0, 3) + "******" + destination.substring(destination.length() - 4);
        }
        return "****";
    }
}

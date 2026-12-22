package com.efactory.hub.shared.text;

import java.util.Locale;

/**
 * Free-text search on back-office lists (FR-SR-01): one typed phrase, matched as a case-insensitive
 * "contains" on each searchable column. Use {@link #like()} with {@code lower(column) like :pattern escape '\'}
 * and {@link #digits()} against mobile numbers, which are stored as digits only.
 */
public record SearchTerms(String like, String digits) {

    /** Longest phrase searched; anything longer is cut, not refused. */
    public static final int MAX_LENGTH = 100;

    /** Fewest digits that are worth matching against mobile numbers. */
    private static final int MIN_DIGITS = 4;

    /** @return the search for the typed text, or {@code null} when nothing was typed */
    public static SearchTerms of(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String phrase = text.strip().replaceAll("\\s+", " ");
        if (phrase.length() > MAX_LENGTH) {
            phrase = phrase.substring(0, MAX_LENGTH);
        }
        String escaped = phrase.toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        String digits = phrase.matches("[+0-9\\s()-]+") ? phrase.replaceAll("[^0-9]", "") : "";
        return new SearchTerms("%" + escaped + "%", digits.length() >= MIN_DIGITS ? "%" + digits + "%" : null);
    }
}

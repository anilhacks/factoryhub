package com.efactory.hub.shared.text;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * How alike two company names are, 0 to 100 (FR-CO-03 "name match across documents"). Ignores case,
 * punctuation and common suffixes (Pvt, Ltd, Private, Limited, LLP ...). The score informs the reviewer;
 * it decides nothing by itself.
 */
public final class NameMatch {

    private static final Set<String> NOISE = Set.of("PVT", "PRIVATE", "LTD", "LIMITED", "LLP", "CO", "COMPANY",
            "INC", "THE", "AND", "M/S", "MS", "INDIA", "ENTERPRISES", "ENTERPRISE");

    private NameMatch() {
    }

    public static int score(String first, String second) {
        if (first == null || second == null || first.isBlank() || second.isBlank()) {
            return 0;
        }
        String a = normalise(first);
        String b = normalise(second);
        if (a.equals(b)) {
            return 100;
        }
        Set<String> wordsA = new HashSet<>(Arrays.asList(a.split(" ")));
        Set<String> wordsB = new HashSet<>(Arrays.asList(b.split(" ")));
        Set<String> common = new HashSet<>(wordsA);
        common.retainAll(wordsB);
        Set<String> all = new HashSet<>(wordsA);
        all.addAll(wordsB);
        double words = all.isEmpty() ? 0 : (double) common.size() / all.size();
        double letters = 1.0 - (double) levenshtein(a, b) / Math.max(a.length(), b.length());
        return (int) Math.round(100 * Math.max(words, letters));
    }

    static String normalise(String name) {
        String upper = name.toUpperCase(Locale.ROOT).replace('&', ' ').replaceAll("[^A-Z0-9/ ]", " ");
        String kept = Arrays.stream(upper.split("\\s+")).filter(word -> !word.isBlank() && !NOISE.contains(word))
                .reduce((x, y) -> x + " " + y).orElse("");
        return kept.isEmpty() ? upper.trim() : kept;
    }

    private static int levenshtein(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }
}

package com.efactory.hub.shared.text;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NameMatchTest {

    @Test
    void ignoresCasePunctuationAndCompanySuffixes() {
        assertThat(NameMatch.score("Acme Gears Pvt. Ltd.", "ACME GEARS PRIVATE LIMITED")).isEqualTo(100);
        assertThat(NameMatch.score("M/s Deccan Machining", "Deccan Machining LLP")).isEqualTo(100);
    }

    @Test
    void scoresSimilarNamesHighAndDifferentNamesLow() {
        assertThat(NameMatch.score("Acme Gear Works", "Acme Gears Works")).isGreaterThan(80);
        assertThat(NameMatch.score("Acme Gears", "Shree Ganesh Castings")).isLessThan(40);
        assertThat(NameMatch.score(null, "Acme")).isZero();
    }
}

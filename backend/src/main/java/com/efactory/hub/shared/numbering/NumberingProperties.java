package com.efactory.hub.shared.numbering;

import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.EnumMap;
import java.util.Map;

/**
 * Number formats ({@code factoryhub.numbering.formats.<type>}), as {@link String#format} patterns with
 * one {@code %d}, for example {@code LEAD-SGN-%06d}. Checked at start-up.
 */
@Validated
@ConfigurationProperties("factoryhub.numbering")
public record NumberingProperties(@NotEmpty Map<NumberType, String> formats) {

    public NumberingProperties {
        formats = new EnumMap<>(formats);
        for (NumberType type : NumberType.values()) {
            String format = formats.get(type);
            if (format == null) {
                throw new IllegalStateException("factoryhub.numbering.formats." + type + " is not set");
            }
            String.format(format, 1L, 2026); // fails fast on a broken pattern (value, year)
        }
    }

    String formatFor(NumberType type) {
        return formats.get(type);
    }
}

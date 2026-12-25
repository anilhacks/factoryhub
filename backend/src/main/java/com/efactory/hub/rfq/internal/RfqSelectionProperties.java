package com.efactory.hub.rfq.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The cascading choices asked for each RFQ part ({@code factoryhub.rfq}, FR-CO-10A, D-67): material, process and
 * any further field, each a tree of options of any depth (level 1 → level 2 → …). Fixed in configuration and
 * shown under Settings → RFQ selections.
 *
 * @param partSelections the fields, in the order the part form shows them
 */
@Validated
@ConfigurationProperties("factoryhub.rfq")
record RfqSelectionProperties(List<@Valid Field> partSelections) {

    /** The code of the "Other" choice offered at every level of a field that allows it. */
    static final String OTHER = "OTHER";

    RfqSelectionProperties {
        partSelections = partSelections == null ? List.of() : List.copyOf(partSelections);
        Set<String> keys = new HashSet<>();
        for (Field field : partSelections) {
            if (!keys.add(field.key())) {
                throw new IllegalArgumentException("factoryhub.rfq.part-selections: keys must be unique: "
                        + field.key());
            }
            checkCodes(field.key(), field.options());
        }
        if (partSelections.stream().filter(Field::materialText).count() > 1) {
            throw new IllegalArgumentException("factoryhub.rfq.part-selections: only one field may fill the "
                    + "part's material text");
        }
    }

    private static void checkCodes(String key, List<Option> options) {
        Set<String> codes = new HashSet<>();
        for (Option option : options) {
            if (OTHER.equals(option.code()) || !codes.add(option.code())) {
                throw new IllegalArgumentException("factoryhub.rfq.part-selections." + key + ": option code "
                        + option.code() + " is reserved or repeated among its siblings");
            }
            checkCodes(key, option.children());
        }
    }

    /**
     * @param key          stable code stored with the part, e.g. MATERIAL
     * @param label        what the form shows, e.g. Material
     * @param required     the RFQ cannot go to engineering until the choice reaches a last level (or Other)
     * @param allowOther   an "Other (specify)" choice at every level, with free text
     * @param materialText the chosen path fills the part's material text (shown to engineering, vendors and the
     *                     client's quotation)
     * @param levels       names of the levels, e.g. Category, Type, Material, Grade
     * @param options      the first level
     */
    record Field(@NotBlank String key, @NotBlank String label, boolean required, boolean allowOther,
            boolean materialText, List<String> levels, List<@Valid Option> options) {

        Field {
            levels = levels == null ? List.of() : List.copyOf(levels);
            options = options == null ? List.of() : List.copyOf(options);
        }

        String levelName(int index) {
            return index < levels.size() ? levels.get(index) : label + " level " + (index + 1);
        }
    }

    /** One choice; its children are the next level's choices (none: this choice completes the field). */
    record Option(@NotBlank String code, @NotBlank String label, List<@Valid Option> children) {

        Option {
            children = children == null ? List.of() : List.copyOf(children);
        }
    }
}

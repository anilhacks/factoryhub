package com.efactory.hub.rfq.internal;

import com.efactory.hub.rfq.internal.RfqInputs.PartChoiceInput;
import com.efactory.hub.rfq.internal.RfqSelectionProperties.Field;
import com.efactory.hub.rfq.internal.RfqSelectionProperties.Option;
import com.efactory.hub.rfq.internal.RfqViews.PartChoiceView;
import com.efactory.hub.rfq.internal.RfqViews.PartChoiceFieldView;
import com.efactory.hub.rfq.internal.RfqViews.PartChoiceOptionView;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The configured part selections (material, process, …; FR-CO-10A, D-67): checks what a part form sends, stores it
 * with the revision as JSON, and says what a required field still lacks.
 */
@Component
class PartSelections {

    /** What is kept with a part revision: the chosen codes, their labels at the time, and any "Other" text. */
    record Stored(String key, List<String> codes, List<String> labels, String otherText) {
    }

    private static final TypeReference<List<Stored>> STORED_LIST = new TypeReference<>() {
    };

    private final RfqSelectionProperties properties;
    private final JsonMapper json;

    PartSelections(RfqSelectionProperties properties, JsonMapper json) {
        this.properties = properties;
        this.json = json;
    }

    List<Field> fields() {
        return properties.partSelections();
    }

    /** The fields and their option trees, for the part form and Settings. */
    List<PartChoiceFieldView> catalogue() {
        return fields().stream().map(field -> new PartChoiceFieldView(field.key(), field.label(), field.required(),
                field.allowOther(), field.materialText(), field.levels(), options(field.options()))).toList();
    }

    private static List<PartChoiceOptionView> options(List<Option> options) {
        return options.stream().map(option -> new PartChoiceOptionView(option.code(), option.label(),
                options(option.children()))).toList();
    }

    /**
     * Checks the part form's choices: known fields, each code one of the choices at its level, "Other" only last
     * and with text. A path may stop early while the RFQ is a draft; {@link #missing} reports it before
     * engineering.
     */
    List<Stored> check(List<PartChoiceInput> inputs) {
        if (inputs == null) {
            return List.of();
        }
        Set<String> seen = new HashSet<>();
        List<Stored> result = new ArrayList<>();
        for (PartChoiceInput input : inputs) {
            Field field = field(input.key()).orElseThrow(() -> invalid("Unknown part selection " + input.key()));
            if (!seen.add(field.key())) {
                throw invalid(field.label() + " is given twice");
            }
            if (input.codes().isEmpty()) {
                continue;
            }
            List<String> labels = new ArrayList<>();
            List<Option> level = field.options();
            String otherText = null;
            for (int index = 0; index < input.codes().size(); index++) {
                String code = input.codes().get(index);
                if (RfqSelectionProperties.OTHER.equals(code)) {
                    if (!field.allowOther()) {
                        throw invalid(field.label() + ": choose one of the listed options");
                    }
                    if (index != input.codes().size() - 1) {
                        throw invalid(field.label() + ": nothing can follow Other");
                    }
                    otherText = input.otherText() == null ? "" : input.otherText().trim();
                    if (otherText.isEmpty()) {
                        throw invalid(field.label() + ": say what Other is");
                    }
                    labels.add("Other");
                    break;
                }
                Option option = level.stream().filter(candidate -> candidate.code().equals(code)).findFirst()
                        .orElseThrow(() -> invalid(field.label() + ": " + code + " is not a choice for "
                                + field.levelName(labels.size())));
                labels.add(option.label());
                level = option.children();
            }
            result.add(new Stored(field.key(), List.copyOf(input.codes()), List.copyOf(labels), otherText));
        }
        return result;
    }

    /** The material text a part gets from its selections, when a field fills it and was chosen. */
    Optional<String> materialText(List<Stored> stored) {
        return fields().stream().filter(Field::materialText).findFirst()
                .flatMap(field -> stored.stream().filter(selection -> selection.key().equals(field.key()))
                        .findFirst())
                .map(PartSelections::summary);
    }

    boolean fillsMaterial() {
        return fields().stream().anyMatch(Field::materialText);
    }

    /** What the part's selections still lack before engineering, as "Material", "Process" … */
    List<String> missing(String storedJson) {
        List<Stored> stored = read(storedJson);
        List<String> missing = new ArrayList<>();
        for (Field field : fields()) {
            Stored selection = stored.stream().filter(item -> item.key().equals(field.key())).findFirst()
                    .orElse(null);
            if (selection == null) {
                if (field.required()) {
                    missing.add(field.label());
                }
                continue;
            }
            if (!complete(field, selection)) {
                missing.add(field.label() + " (choose down to " + field.levelName(selection.codes().size())
                        + ")");
            }
        }
        return missing;
    }

    /** The stored choices, labelled for the part views; fields no longer configured are still shown. */
    List<PartChoiceView> views(String storedJson) {
        List<Stored> stored = read(storedJson);
        List<PartChoiceView> views = new ArrayList<>();
        for (Field field : fields()) {
            stored.stream().filter(item -> item.key().equals(field.key())).findFirst().ifPresent(item ->
                    views.add(view(field.label(), item, complete(field, item))));
        }
        stored.stream().filter(item -> field(item.key()).isEmpty())
                .forEach(item -> views.add(view(item.key(), item, true)));
        return views;
    }

    private static PartChoiceView view(String label, Stored item, boolean complete) {
        return new PartChoiceView(item.key(), label, item.codes(), item.labels(), item.otherText(),
                summary(item), complete);
    }

    String write(List<Stored> stored) {
        return json.writeValueAsString(stored);
    }

    List<Stored> read(String storedJson) {
        if (storedJson == null || storedJson.isBlank()) {
            return List.of();
        }
        return json.readValue(storedJson, STORED_LIST);
    }

    /** For the audit trail: key → summary. */
    Map<String, String> auditView(String storedJson) {
        Map<String, String> view = new java.util.LinkedHashMap<>();
        read(storedJson).forEach(item -> view.put(item.key(), summary(item)));
        return view;
    }

    static String summary(Stored item) {
        List<String> parts = new ArrayList<>(item.labels());
        if (item.otherText() != null && !parts.isEmpty()) {
            parts.set(parts.size() - 1, "Other: " + item.otherText());
        }
        return String.join(" / ", parts);
    }

    /** The path reaches a last level, or Other, under today's configuration. */
    private static boolean complete(Field field, Stored item) {
        List<Option> level = field.options();
        for (String code : item.codes()) {
            if (RfqSelectionProperties.OTHER.equals(code)) {
                return field.allowOther();
            }
            Option option = level.stream().filter(candidate -> candidate.code().equals(code)).findFirst()
                    .orElse(null);
            if (option == null) {
                return false;
            }
            level = option.children();
        }
        return level.isEmpty();
    }

    private Optional<Field> field(String key) {
        return fields().stream().filter(field -> field.key().equals(key)).findFirst();
    }

    private static BusinessException invalid(String message) {
        return new BusinessException("PART_SELECTION_INVALID", HttpStatus.BAD_REQUEST, message);
    }
}

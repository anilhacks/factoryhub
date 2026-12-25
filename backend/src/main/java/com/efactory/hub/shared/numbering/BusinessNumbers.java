package com.efactory.hub.shared.numbering;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Year;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Business numbers such as Lead Numbers (ST-05.3), drawn from a database sequence owned by the
 * module that uses them and formatted with an Admin-configurable pattern (NFR-11). Formats are
 * interim until open decision O-07 is closed (D-18).
 */
@Service
public class BusinessNumbers {

    private final JdbcTemplate jdbc;
    private final NumberingProperties properties;

    BusinessNumbers(JdbcTemplate jdbc, NumberingProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    /**
     * Next number for {@code type}, for example {@code LEAD-SGN-000001}. The pattern gets the sequence value as
     * argument 1 and the current year (India) as argument 2, so {@code EFG-REF-%2$d-%1$05d} gives
     * {@code EFG-REF-2026-00001}. Gaps are possible if a transaction rolls back.
     */
    public String next(NumberType type) {
        Long value = jdbc.queryForObject("select nextval(?::regclass)", Long.class, type.sequence());
        return String.format(properties.formatFor(type), value, Year.now(INDIA).getValue());
    }

    /**
     * Every number format with the number last issued (null before the first) and the one that comes next,
     * read without drawing from the sequence. The next number can still be skipped if a transaction rolls back.
     */
    List<NumberFormatView> formats() {
        int year = Year.now(INDIA).getValue();
        return Arrays.stream(NumberType.values()).map(type -> {
            String format = properties.formatFor(type);
            String[] name = type.sequence().split("\\.");
            Map<String, Object> state = jdbc.queryForMap(
                    "select last_value, start_value, increment_by from pg_sequences "
                            + "where schemaname = ? and sequencename = ?", name[0], name[1]);
            Long last = state.get("last_value") == null ? null : ((Number) state.get("last_value")).longValue();
            long next = last == null ? ((Number) state.get("start_value")).longValue()
                    : last + ((Number) state.get("increment_by")).longValue();
            return new NumberFormatView(type.name(), type.label(), type.usedFor(), format, type.sequence(),
                    String.format(format, 1L, year), last == null ? null : String.format(format, last, year),
                    String.format(format, next, year));
        }).toList();
    }

    /**
     * @param example the first number the format gives this year
     * @param lastIssued null until the first number is issued
     */
    @Schema(requiredProperties = {"type", "label", "usedFor", "format", "sequence", "example", "next"})
    record NumberFormatView(String type, String label, String usedFor, String format, String sequence,
            String example, String lastIssued, String next) {
    }

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
}

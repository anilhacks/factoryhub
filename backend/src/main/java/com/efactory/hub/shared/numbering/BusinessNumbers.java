package com.efactory.hub.shared.numbering;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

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

    /** Next number for {@code type}, for example {@code LEAD-000001}. Gaps are possible if a transaction rolls back. */
    public String next(NumberType type) {
        Long value = jdbc.queryForObject("select nextval(?::regclass)", Long.class, type.sequence());
        return String.format(properties.formatFor(type), value);
    }
}

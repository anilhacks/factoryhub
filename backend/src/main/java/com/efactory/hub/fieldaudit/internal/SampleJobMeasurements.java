package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.shared.persistence.Ids;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Measured characteristics of a sample job against the drawing's tolerances (FR-VO-11). */
@Component
class SampleJobMeasurements {

    private final JdbcTemplate jdbc;

    SampleJobMeasurements(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Measurement> of(UUID sampleJobId) {
        return jdbc.query("""
                        select characteristic, nominal, lower_tolerance, upper_tolerance, measured
                          from field_audit.measurement where sample_job_id = ? order by sort_order""",
                (row, index) -> new Measurement(row.getString(1), row.getBigDecimal(2), row.getBigDecimal(3),
                        row.getBigDecimal(4), row.getBigDecimal(5)), sampleJobId);
    }

    void replace(UUID sampleJobId, List<Measurement> measurements) {
        jdbc.update("delete from field_audit.measurement where sample_job_id = ?", sampleJobId);
        int order = 0;
        for (Measurement measurement : measurements) {
            jdbc.update("""
                            insert into field_audit.measurement (id, sample_job_id, characteristic, nominal,
                                   lower_tolerance, upper_tolerance, measured, sort_order)
                            values (?, ?, ?, ?, ?, ?, ?, ?)""",
                    Ids.newId(), sampleJobId, measurement.characteristic(), measurement.nominal(),
                    measurement.lowerTolerance(), measurement.upperTolerance(), measurement.measured(), order++);
        }
    }

    /**
     * One characteristic: nominal size, tolerance below (zero or negative) and above (zero or positive),
     * and what was measured.
     */
    record Measurement(String characteristic, BigDecimal nominal, BigDecimal lowerTolerance,
            BigDecimal upperTolerance, BigDecimal measured) {

        boolean withinTolerance() {
            return measured.compareTo(nominal.add(lowerTolerance)) >= 0
                    && measured.compareTo(nominal.add(upperTolerance)) <= 0;
        }
    }
}

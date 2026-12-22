package com.efactory.hub.vendor.internal;

import com.efactory.hub.shared.persistence.Ids;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Hourly rates by machine type on a rate card, and the benchmark against other vendors (ST-12.1, D-36). */
@Component
class RateCardLines {

    private final JdbcTemplate jdbc;

    RateCardLines(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Line> of(UUID rateCardId) {
        return jdbc.query("""
                        select machine_type, hourly_rate from vendor.rate_card_line
                         where rate_card_id = ? order by sort_order""",
                (row, index) -> new Line(row.getString(1), row.getBigDecimal(2)), rateCardId);
    }

    void replace(UUID rateCardId, List<Line> lines) {
        jdbc.update("delete from vendor.rate_card_line where rate_card_id = ?", rateCardId);
        int order = 0;
        for (Line line : lines) {
            jdbc.update("""
                            insert into vendor.rate_card_line (id, rate_card_id, machine_type, hourly_rate, sort_order)
                            values (?, ?, ?, ?, ?)""",
                    Ids.newId(), rateCardId, line.machineType(), line.hourlyRate(), order++);
        }
    }

    /**
     * Other vendors' hourly rates for the same machine type (matched without regard to case), from vendors
     * in the same preliminary tier when the vendor has one.
     */
    Benchmark benchmark(UUID vendorId, UUID tierId, String machineType) {
        return jdbc.queryForObject("""
                        select count(*), min(l.hourly_rate),
                               percentile_cont(0.5) within group (order by l.hourly_rate), max(l.hourly_rate)
                          from vendor.rate_card_line l
                          join vendor.rate_card c on c.id = l.rate_card_id
                          join vendor.vendor v on v.id = c.vendor_id
                         where c.vendor_id <> ? and lower(trim(l.machine_type)) = lower(trim(?))
                           and (cast(? as uuid) is null or v.tier_id = ?)""",
                (row, index) -> new Benchmark(machineType, row.getInt(1), row.getBigDecimal(2),
                        row.getBigDecimal(3), row.getBigDecimal(4)),
                vendorId, machineType, tierId, tierId);
    }

    record Line(String machineType, BigDecimal hourlyRate) {
    }

    record Benchmark(String machineType, int vendors, BigDecimal min, BigDecimal median, BigDecimal max) {
    }
}

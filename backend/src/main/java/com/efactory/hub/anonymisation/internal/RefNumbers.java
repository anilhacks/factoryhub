package com.efactory.hub.anonymisation.internal;

import com.efactory.hub.iam.Caller;
import com.efactory.hub.shared.numbering.BusinessNumbers;
import com.efactory.hub.shared.numbering.NumberType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** The eFactory Ref No. of each RFQ (ST-15.1): one per RFQ, stable across revisions, no customer data in it. */
@Component
class RefNumbers {

    private final JdbcTemplate jdbc;
    private final BusinessNumbers numbers;

    RefNumbers(JdbcTemplate jdbc, BusinessNumbers numbers) {
        this.jdbc = jdbc;
        this.numbers = numbers;
    }

    Optional<String> find(UUID rfqId) {
        return jdbc.queryForList("select ref_no from anon.ref_number where rfq_id = ?", String.class, rfqId).stream()
                .findFirst();
    }

    /** The RFQ's Ref No., assigned now if it has none. */
    @Transactional
    String ensure(UUID rfqId) {
        Optional<String> existing = find(rfqId);
        if (existing.isPresent()) {
            return existing.get();
        }
        String refNo = numbers.next(NumberType.REF);
        jdbc.update("""
                        insert into anon.ref_number (rfq_id, ref_no, assigned_at, assigned_by) values (?, ?, ?, ?)
                        on conflict (rfq_id) do nothing""",
                rfqId, refNo, Timestamp.from(Instant.now()), Caller.userId().orElse(null));
        return find(rfqId).orElseThrow();
    }
}

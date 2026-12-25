package com.efactory.hub.anonymisation.internal;

import com.efactory.hub.anonymisation.ReleasedDrawings;
import com.efactory.hub.documents.Files;
import com.efactory.hub.rfq.RfqDrawings;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The released anonymised drawings, for vendor RFQs (EP-17). */
@Service
class ReleasedDrawingsService implements ReleasedDrawings {

    private final RefNumbers refs;
    private final ReleaseRepository releases;
    private final AnonymisedFileRepository anonymised;
    private final RfqDrawings drawings;
    private final Files files;
    private final JdbcTemplate jdbc;

    ReleasedDrawingsService(RefNumbers refs, ReleaseRepository releases, AnonymisedFileRepository anonymised,
            RfqDrawings drawings, Files files, JdbcTemplate jdbc) {
        this.refs = refs;
        this.releases = releases;
        this.anonymised = anonymised;
        this.drawings = drawings;
        this.files = files;
        this.jdbc = jdbc;
    }

    @Override
    public Optional<String> refNo(UUID rfqId) {
        return refs.find(rfqId);
    }

    @Override
    public Optional<UUID> rfqByRef(String refNo) {
        return jdbc.queryForList("select rfq_id from anon.ref_number where ref_no = ?", UUID.class, refNo).stream()
                .findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ReleasedSet> latest(UUID rfqId) {
        Release release = releases.findByRfqIdOrderByReleaseNoDesc(rfqId).stream()
                .filter(candidate -> candidate.getStatus() == Release.Status.RELEASED).findFirst().orElse(null);
        String refNo = refs.find(rfqId).orElse(null);
        if (release == null || refNo == null) {
            return Optional.empty();
        }
        Map<UUID, AnonymisedFile> bySource = anonymised.findByRfqId(rfqId).stream()
                .collect(Collectors.toMap(AnonymisedFile::getSourceFileId, Function.identity()));
        List<ReleasedFile> released = new ArrayList<>();
        for (UUID sourceId : release.sourceFiles()) {
            AnonymisedFile row = bySource.get(sourceId);
            if (row == null || row.getUpdatedAt().isAfter(release.getReleasedAt())) {
                // Changed after the check: never hand out a copy nobody checked (release withdrawal covers this).
                return Optional.empty();
            }
            if (row.getMethod() == AnonymisedFile.Method.EXCLUDED || row.getAnonymisedFileId() == null) {
                continue;
            }
            files.find(row.getAnonymisedFileId()).ifPresent(file -> released.add(new ReleasedFile(sourceId, file)));
        }
        released.sort(Comparator.comparing(file -> file.file().fileName()));
        boolean current = release.sourceFiles().equals(drawings.currentFileIds(rfqId));
        return Optional.of(new ReleasedSet(refNo, release.getReleaseNo(), release.getReleasedAt(), current,
                released));
    }
}

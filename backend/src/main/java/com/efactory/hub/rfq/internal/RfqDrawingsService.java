package com.efactory.hub.rfq.internal;

import com.efactory.hub.documents.Files;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.rfq.RfqDrawings;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** {@link RfqDrawings} for the Anonymisation module. */
@Service
class RfqDrawingsService implements RfqDrawings {

    private final RfqRepository rfqs;
    private final PartRepository parts;
    private final PartRevisionRepository revisions;
    private final RevisionFileRepository revisionFiles;
    /** Lazy: the presenter needs the workflow engine, which needs the gates that use this service. */
    private final ObjectProvider<RfqPresenter> presenter;
    private final Files files;

    RfqDrawingsService(RfqRepository rfqs, PartRepository parts, PartRevisionRepository revisions,
            RevisionFileRepository revisionFiles, ObjectProvider<RfqPresenter> presenter, Files files) {
        this.rfqs = rfqs;
        this.parts = parts;
        this.revisions = revisions;
        this.revisionFiles = revisionFiles;
        this.presenter = presenter;
        this.files = files;
    }

    @Override
    @Transactional(readOnly = true)
    public RfqCard rfq(UUID rfqId) {
        RfqRules.requireStaff(Permissions.RFQ_VIEW);
        Rfq rfq = rfqs.findById(rfqId).orElseThrow(RfqRules::notFound);
        boolean engineering = RfqStatus.ENGINEERING.contains(rfq.getStatus());
        return new RfqCard(rfq.getId(), rfq.getLeadNumber(), rfq.getTitle(), rfq.getStatus().name(),
                presenter.getObject().statusName(rfq.getStatus()), rfq.getCustomerId(), rfq.getEngineerUserId(), engineering);
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> currentFileIds(UUID rfqId) {
        Set<UUID> ids = new HashSet<>();
        for (Part part : parts.findByRfqIdOrderByPosition(rfqId)) {
            if (!part.isRemoved()) {
                revisions.findByPartIdAndRevision(part.getId(), part.getCurrentRevision()).ifPresent(current ->
                        revisionFiles.findByRevisionIdOrderByAddedAt(current.getId())
                                .forEach(file -> ids.add(file.getFileId())));
            }
        }
        return ids;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SourceFile> currentFiles(UUID rfqId) {
        RfqRules.requireStaff(Permissions.RFQ_VIEW);
        List<SourceFile> result = new ArrayList<>();
        for (Part part : parts.findByRfqIdOrderByPosition(rfqId)) {
            if (part.isRemoved()) {
                continue;
            }
            PartRevision current = revisions.findByPartIdAndRevision(part.getId(), part.getCurrentRevision())
                    .orElseThrow();
            for (RevisionFile file : revisionFiles.findByRevisionIdOrderByAddedAt(current.getId())) {
                files.find(file.getFileId()).ifPresent(info -> result.add(new SourceFile(part.getId(), part.label(),
                        current.getName(), current.getRevision(), file.getKind().name(), info)));
            }
        }
        return result;
    }
}

package com.efactory.hub.rfq.internal;

import com.efactory.hub.iam.Caller;
import com.efactory.hub.rfq.RfqQuoting;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The RFQ as the Quotation module sees it (EP-17). */
@Service
class RfqQuotingService implements RfqQuoting {

    private static final Set<String> ACTIONS = Set.of("send-to-vendors", "no-quote", "mark-lost");
    private static final Set<String> SYSTEM_ACTIONS = Set.of("send-quote", "followed-up", "win");

    private final RfqRepository rfqs;
    private final PartRepository parts;
    private final PartRevisionRepository revisions;
    private final RevisionFileRepository revisionFiles;
    private final PartReviewRepository reviews;
    private final RfqTransitions transitions;
    private final RfqNotices notices;

    RfqQuotingService(RfqRepository rfqs, PartRepository parts, PartRevisionRepository revisions,
            RevisionFileRepository revisionFiles, PartReviewRepository reviews, RfqTransitions transitions,
            RfqNotices notices) {
        this.rfqs = rfqs;
        this.parts = parts;
        this.revisions = revisions;
        this.revisionFiles = revisionFiles;
        this.reviews = reviews;
        this.transitions = transitions;
        this.notices = notices;
    }

    @Override
    @Transactional(readOnly = true)
    public List<VendorPart> vendorParts(UUID rfqId) {
        List<Part> active = parts.findByRfqIdOrderByPosition(rfqId).stream().filter(part -> !part.isRemoved())
                .toList();
        Map<UUID, PartReview> byPart = reviews.findByPartIdIn(active.stream().map(Part::getId).toList()).stream()
                .collect(Collectors.toMap(PartReview::getPartId, Function.identity()));
        List<VendorPart> result = new ArrayList<>();
        for (Part part : active) {
            PartReview review = byPart.get(part.getId());
            if (review == null || review.getFeasibility() == PartReview.Feasibility.NOT_FEASIBLE) {
                continue;
            }
            PartRevision current = revisions.findByPartIdAndRevision(part.getId(), part.getCurrentRevision())
                    .orElse(null);
            if (current == null) {
                continue;
            }
            List<UUID> fileIds = revisionFiles.findByRevisionIdIn(revisions.findByPartIdOrderByRevisionDesc(
                    part.getId()).stream().map(PartRevision::getId).toList()).stream()
                    .map(RevisionFile::getFileId).distinct().toList();
            result.add(new VendorPart(part.getId(), part.label(), current.getRevision(),
                    review.getVendorDescription(), current.getQuantity(), current.getMaterial(),
                    current.getTolerance(), review.getFeasibility().name(), review.requiredSkills(), fileIds));
        }
        return result;
    }

    @Override
    @Transactional
    public String move(UUID rfqId, String action, String reason) {
        if (!ACTIONS.contains(action) || !Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Rfq rfq = rfqs.findById(rfqId).orElseThrow(RfqRules::notFound);
        String cleanReason = RfqService.clean(reason);
        RfqStatus to = transitions.move(rfq, action, cleanReason);
        if ("no-quote".equals(action)) {
            notices.tellClient(rfq, "We cannot quote " + RfqNotices.number(rfq), "Thank you for your RFQ "
                    + RfqNotices.number(rfq) + " (\"" + rfq.getTitle() + "\"). After reviewing it with our "
                    + "manufacturing network, factoryHub is unable to quote it:\n\n" + cleanReason
                    + "\n\nThe enquiry is now closed. Your factoryHub contact will be glad to discuss changes "
                    + "that would let us quote.");
            notices.tellEngineering(rfq, RfqNotices.number(rfq) + " closed as not quoted", RfqNotices.number(rfq)
                    + " (\"" + rfq.getTitle() + "\") was closed as not quoted: " + cleanReason);
        }
        return to.name();
    }

    @Override
    @Transactional
    public String moveAsSystem(UUID rfqId, String action, String reason) {
        if (!SYSTEM_ACTIONS.contains(action)) {
            throw Caller.forbidden();
        }
        Rfq rfq = rfqs.findById(rfqId).orElseThrow(RfqRules::notFound);
        return transitions.moveAsSystem(rfq, action, RfqService.clean(reason)).name();
    }

    @Override
    @Transactional(readOnly = true)
    public QuotingRfq rfq(UUID rfqId) {
        Rfq rfq = rfqs.findById(rfqId).orElseThrow(RfqRules::notFound);
        return new QuotingRfq(rfq.getId(), RfqNotices.number(rfq), rfq.getTitle(), rfq.getStatus().name(),
                rfq.getCustomerId(), rfq.getCompanyName(), rfq.getContactName(), rfq.getContactEmail(),
                rfq.getPoNumber(), rfq.getSalesOwnerId(), rfq.getEngineerUserId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientPart> clientParts(UUID rfqId) {
        List<ClientPart> result = new ArrayList<>();
        for (Part part : parts.findByRfqIdOrderByPosition(rfqId)) {
            if (part.isRemoved()) {
                continue;
            }
            revisions.findByPartIdAndRevision(part.getId(), part.getCurrentRevision()).ifPresent(current ->
                    result.add(new ClientPart(part.getId(), part.label(), current.getRevision(), current.getName(),
                            current.getCustomerPartNumber(), current.getMaterial(), current.getQuantity())));
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public void tellClient(UUID rfqId, String subject, String body) {
        rfqs.findById(rfqId).ifPresent(rfq -> notices.tellClient(rfq, subject, body));
    }

    @Override
    @Transactional(readOnly = true)
    public void tellEngineering(UUID rfqId, String subject, String body) {
        rfqs.findById(rfqId).ifPresent(rfq -> notices.tellEngineering(rfq, subject, body));
    }

    @Override
    @Transactional(readOnly = true)
    public String status(UUID rfqId) {
        return rfqs.findById(rfqId).orElseThrow(RfqRules::notFound).getStatus().name();
    }
}

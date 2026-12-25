package com.efactory.hub.rfq.internal;

import com.efactory.hub.customer.CustomerDirectory;
import com.efactory.hub.customer.CustomerDirectory.CustomerCard;
import com.efactory.hub.documents.Files;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.rfq.internal.RfqViews.PartFileView;
import com.efactory.hub.rfq.internal.RfqViews.PartReviewView;
import com.efactory.hub.rfq.internal.RfqViews.PartRevisionView;
import com.efactory.hub.rfq.internal.RfqViews.RfqClient;
import com.efactory.hub.rfq.internal.RfqViews.RfqDetail;
import com.efactory.hub.rfq.internal.RfqViews.RfqHistoryEntry;
import com.efactory.hub.rfq.internal.RfqViews.RfqLinkedCustomer;
import com.efactory.hub.rfq.internal.RfqViews.RfqPartView;
import com.efactory.hub.rfq.internal.RfqViews.RfqPerson;
import com.efactory.hub.rfq.internal.RfqViews.RfqSummary;
import com.efactory.hub.workflow.GateResult;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Builds the RFQ views. */
@Component
class RfqPresenter {

    private final PartRepository parts;
    private final PartRevisionRepository revisions;
    private final RevisionFileRepository revisionFiles;
    private final RfqStatusHistoryRepository history;
    private final RfqRules rules;
    private final WorkflowEngine workflow;
    private final UserDirectory users;
    private final CustomerDirectory customers;
    private final Files files;
    private final PartReviewRepository reviews;
    private final RfqQueryRepository queries;
    private final PartSelections selections;

    RfqPresenter(PartRepository parts, PartRevisionRepository revisions, RevisionFileRepository revisionFiles,
            RfqStatusHistoryRepository history, RfqRules rules, WorkflowEngine workflow, UserDirectory users,
            CustomerDirectory customers, Files files, PartReviewRepository reviews,
            RfqQueryRepository queries, PartSelections selections) {
        this.parts = parts;
        this.revisions = revisions;
        this.revisionFiles = revisionFiles;
        this.history = history;
        this.rules = rules;
        this.workflow = workflow;
        this.users = users;
        this.customers = customers;
        this.files = files;
        this.reviews = reviews;
        this.queries = queries;
        this.selections = selections;
    }

    RfqSummary summary(Rfq rfq) {
        int partCount = (int) parts.findByRfqIdOrderByPosition(rfq.getId()).stream()
                .filter(part -> !part.isRemoved()).count();
        return new RfqSummary(rfq.getId(), rfq.getLeadNumber(), rfq.getSource().name(), rfq.getStatus().name(),
                statusName(rfq.getStatus()), rfq.getTitle(), rfq.getCompanyName(), rfq.getCustomerId(), partCount,
                person(rfq.getEngineerUserId()), person(rfq.getSalesOwnerId()), rfq.getReviewDueAt(),
                rfq.getSubmittedAt(), rfq.getCreatedAt());
    }

    RfqDetail detail(Rfq rfq) {
        boolean staff = !RfqRules.isCustomer();
        List<Part> rfqParts = parts.findByRfqIdOrderByPosition(rfq.getId());
        Map<UUID, PartReview> reviewByPart = staff ? reviews.findByPartIdIn(rfqParts.stream().map(Part::getId)
                .toList()).stream().collect(Collectors.toMap(PartReview::getPartId, Function.identity())) : Map.of();
        List<RfqPartView> partViews = rfqParts.stream().map(part -> part(part, reviewByPart.get(part.getId())))
                .toList();
        List<RfqHistoryEntry> entries = history.findByRfqIdOrderByChangedAtDesc(rfq.getId()).stream()
                .map(entry -> new RfqHistoryEntry(entry.getFromStatus() == null ? null : entry.getFromStatus().name(),
                        entry.getToStatus().name(), statusName(entry.getToStatus()), entry.getReason(),
                        entry.getChangedAt(), name(entry.getChangedBy())))
                .toList();
        boolean intake = RfqStatus.INTAKE.contains(rfq.getStatus());
        List<String> missing = intake ? rules.readiness(rfq.getId()).missing() : List.of();
        boolean canReview = staff && Caller.hasPermission(Permissions.RFQ_ENGINEER)
                && RfqStatus.REVIEWABLE.contains(rfq.getStatus());
        List<String> reviewMissing = List.of();
        if (staff && RfqStatus.REVIEWABLE.contains(rfq.getStatus())) {
            GateResult ready = rules.vendorReadiness(rfq.getId());
            reviewMissing = ready.passed() ? List.of() : ready.missing().isEmpty() ? List.of(ready.message())
                    : ready.missing();
        }
        return new RfqDetail(rfq.getId(), rfq.getLeadNumber(), rfq.getSource().name(), rfq.getStatus().name(),
                statusName(rfq.getStatus()), rfq.getTitle(), rfq.getRequirements(),
                new RfqClient(rfq.getCompanyName(), rfq.getGstin(), rfq.getContactName(), rfq.getContactEmail(),
                        rfq.getContactMobile()),
                linkedCustomer(rfq.getCustomerId()), rfq.getPoNumber(),
                rfq.getPoFileId() == null ? null : files.find(rfq.getPoFileId()).orElse(null),
                person(rfq.getEngineerUserId()), person(rfq.getSalesOwnerId()), rfq.getReviewDueAt(),
                rfq.getSubmittedAt(), partViews, entries,
                workflow.availableActions(RfqRules.WORKFLOW, RfqRules.ref(rfq), rfq.getStatus().name()),
                RfqRules.mayEdit(rfq), RfqRules.mayRevise(rfq), missing,
                staff && Caller.hasPermission(Permissions.RFQ_ASSIGN) && RfqStatus.ENGINEERING.contains(rfq.getStatus()),
                staff && Caller.hasPermission(Permissions.RFQ_INTAKE) && rfq.getSource() == Rfq.Source.SALES
                        && RfqStatus.INTAKE.contains(rfq.getStatus()),
                canReview, reviewMissing, queries.countByRfqIdAndStatus(rfq.getId(), RfqQuery.Status.OPEN),
                rfq.getCreatedAt());
    }

    private RfqLinkedCustomer linkedCustomer(UUID customerId) {
        if (customerId == null) {
            return null;
        }
        CustomerCard card = customers.find(customerId).orElse(null);
        if (card == null) {
            return null;
        }
        GateResult access = customers.rfqAccess(customerId);
        return new RfqLinkedCustomer(card.id(), card.companyName(), card.leadNumber(), card.customerNumber(),
                card.statusName(), access.passed(), access.passed() ? null : access.message(), access.missing());
    }

    private RfqPartView part(Part part, PartReview review) {
        List<PartRevision> all = revisions.findByPartIdOrderByRevisionDesc(part.getId());
        Map<UUID, List<RevisionFile>> filesByRevision = revisionFiles.findByRevisionIdIn(
                all.stream().map(PartRevision::getId).toList()).stream()
                .collect(Collectors.groupingBy(RevisionFile::getRevisionId));
        Function<PartRevision, PartRevisionView> view = revision -> revision(revision,
                filesByRevision.getOrDefault(revision.getId(), List.of()));
        PartRevision current = all.stream().filter(revision -> revision.getRevision() == part.getCurrentRevision())
                .findFirst().orElseThrow();
        PartReviewView reviewView = review == null ? null : new PartReviewView(review.getRevision(),
                review.getRevision() == part.getCurrentRevision(), review.getFeasibility().name(),
                review.getDfmNotes(), review.requiredSkills(), review.getVendorDescription(),
                name(review.getUpdatedBy()), review.getUpdatedAt());
        return new RfqPartView(part.getId(), part.label(), view.apply(current), all.stream().map(view).toList(),
                part.isRemoved(), reviewView);
    }

    private PartRevisionView revision(PartRevision revision, List<RevisionFile> attached) {
        List<PartFileView> fileViews = attached.stream()
                .map(file -> files.find(file.getFileId()).map(info -> new PartFileView(file.getKind().name(), info)))
                .flatMap(java.util.Optional::stream).toList();
        return new PartRevisionView(revision.getId(), revision.getRevision(), revision.getName(),
                revision.getCustomerPartNumber(), revision.getMaterial(), revision.getQuantity(),
                revision.getTolerance(), revision.getNotes(), revision.getChangeNote(), fileViews,
                selections.views(revision.getSelections()), revision.getCreatedAt(), name(revision.getCreatedBy()));
    }

    String statusName(RfqStatus status) {
        return workflow.statusName(RfqRules.WORKFLOW, status.name());
    }

    RfqPerson person(UUID userId) {
        return userId == null ? null : users.find(userId).map(contact -> new RfqPerson(userId,
                contact.displayName())).orElse(null);
    }

    private String name(UUID userId) {
        return userId == null ? null : users.find(userId).map(UserDirectory.Contact::displayName).orElse(null);
    }
}

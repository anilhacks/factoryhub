package com.efactory.hub.rfq.internal;

import com.efactory.hub.customer.CustomerDirectory;
import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.Files;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.workflow.GateResult;
import com.efactory.hub.workflow.RecordRef;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Who may see and change an RFQ, and what it lacks before engineering (FR-OR-02, ST-08.3, ST-14.3). */
@Component
class RfqRules {

    static final String WORKFLOW = "enquiry";

    private final RfqRepository rfqs;
    private final PartRepository parts;
    private final PartRevisionRepository revisions;
    private final RevisionFileRepository files;
    private final CustomerDirectory customers;
    private final Files fileStore;
    private final PartReviewRepository reviews;
    private final PartSelections selections;

    RfqRules(RfqRepository rfqs, PartRepository parts, PartRevisionRepository revisions, RevisionFileRepository files,
            CustomerDirectory customers, Files fileStore, PartReviewRepository reviews, PartSelections selections) {
        this.rfqs = rfqs;
        this.parts = parts;
        this.revisions = revisions;
        this.files = files;
        this.customers = customers;
        this.fileStore = fileStore;
        this.reviews = reviews;
        this.selections = selections;
    }

    static RecordRef ref(Rfq rfq) {
        String number = rfq.getLeadNumber() == null ? "Draft RFQ" : rfq.getLeadNumber();
        return new RecordRef(rfq.getId(), rfq.getCustomerId(), number + " · " + rfq.getCompanyName() + " · "
                + rfq.getTitle(), "/backoffice/leads/" + rfq.getId());
    }

    static boolean isCustomer() {
        return Caller.audience().filter(audience -> audience == Audience.CUSTOMER).isPresent();
    }

    /** An RFQ the caller may see: their own company's (not another's), or any for staff with rfq:view. */
    Rfq visible(UUID rfqId) {
        Rfq rfq = rfqs.findById(rfqId).orElseThrow(RfqRules::notFound);
        if (isCustomer()) {
            if (!Objects.equals(rfq.getCustomerId(), Caller.requireTenant(Audience.CUSTOMER))) {
                throw notFound();
            }
            return rfq;
        }
        requireStaff(Permissions.RFQ_VIEW);
        return rfq;
    }

    static void requireStaff(String permission) {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(permission);
    }

    /** Details and revision 1 may be edited in place by this caller now (before engineering). */
    static boolean mayEdit(Rfq rfq) {
        if (isCustomer()) {
            return Caller.hasPermission(Permissions.RFQ_RAISE)
                    && (rfq.getStatus() == RfqStatus.DRAFT || rfq.getStatus() == RfqStatus.DETAILS_INCOMPLETE);
        }
        return Caller.isStaff() && Caller.hasPermission(Permissions.RFQ_INTAKE)
                && (rfq.getStatus() == RfqStatus.LEAD_CREATED || rfq.getStatus() == RfqStatus.DETAILS_INCOMPLETE);
    }

    /** Parts may be changed by a new revision by this caller now (in engineering, ST-14.4). */
    static boolean mayRevise(Rfq rfq) {
        if (!RfqStatus.ENGINEERING.contains(rfq.getStatus())) {
            return false;
        }
        if (isCustomer()) {
            return Caller.hasPermission(Permissions.RFQ_RAISE);
        }
        return Caller.isStaff() && (Caller.hasPermission(Permissions.RFQ_INTAKE)
                || Caller.hasPermission(Permissions.RFQ_ENGINEER));
    }

    static void requireEdit(Rfq rfq) {
        if (!mayEdit(rfq)) {
            throw new BusinessException("RFQ_NOT_EDITABLE", HttpStatus.CONFLICT, RfqStatus.ENGINEERING.contains(
                    rfq.getStatus()) ? "The RFQ is in engineering: change a part by revising it"
                    : "This RFQ cannot be changed now");
        }
    }

    static void requireRevise(Rfq rfq) {
        if (!mayRevise(rfq)) {
            throw new BusinessException("RFQ_NOT_REVISABLE", HttpStatus.CONFLICT,
                    "Parts are revised once the RFQ is in engineering; before that, edit them directly");
        }
    }

    /**
     * Checks a file the caller wants on this RFQ: one already on it, or a finished upload of their own kind
     * (the customer's RFQ_FILE, or staff's ENQUIRY_FILE).
     */
    FileInfo requireUsableFile(Rfq rfq, UUID fileId) {
        FileInfo file = fileStore.find(fileId).orElseThrow(RfqRules::fileNotUsable);
        if (onRfq(rfq.getId()).contains(fileId) || Objects.equals(rfq.getPoFileId(), fileId)) {
            return file;
        }
        boolean customerFile = file.purpose() == FilePurpose.RFQ_FILE && rfq.getCustomerId() != null
                && Objects.equals(file.tenantId(), rfq.getCustomerId());
        boolean staffFile = file.purpose() == FilePurpose.ENQUIRY_FILE;
        if (isCustomer() ? customerFile : (staffFile || customerFile)) {
            return file;
        }
        throw fileNotUsable();
    }

    /** Every file ID on any revision of the RFQ. */
    Set<UUID> onRfq(UUID rfqId) {
        List<UUID> revisionIds = parts.findByRfqIdOrderByPosition(rfqId).stream()
                .flatMap(part -> revisions.findByPartIdOrderByRevisionDesc(part.getId()).stream())
                .map(PartRevision::getId).toList();
        Set<UUID> ids = new HashSet<>();
        files.findByRevisionIdIn(revisionIds).forEach(file -> ids.add(file.getFileId()));
        return ids;
    }

    /** What stops the RFQ going to engineering (gate rfq-ready-for-review). */
    @Transactional(readOnly = true)
    GateResult readiness(UUID rfqId) {
        Rfq rfq = rfqs.findById(rfqId).orElse(null);
        if (rfq == null) {
            return GateResult.fail("RFQ_NOT_FOUND", "RFQ not found");
        }
        List<String> missing = new ArrayList<>();
        String code = "RFQ_INCOMPLETE";
        String message = "The RFQ is not complete";
        if (rfq.getCustomerId() == null) {
            code = "CLIENT_NOT_REGISTERED";
            message = "The client must register, complete KYC and sign the NDA and MSA first";
            missing.add("The client's customer account: invite them to register, or link their account");
        } else {
            GateResult access = customers.rfqAccess(rfq.getCustomerId());
            if (!access.passed()) {
                code = access.code();
                message = access.message();
                missing.add(access.message());
                access.missing().forEach(item -> missing.add(item));
            }
        }
        if (rfq.getTitle() == null || rfq.getTitle().isBlank()) {
            missing.add("A title");
        }
        List<Part> active = parts.findByRfqIdOrderByPosition(rfqId).stream().filter(part -> !part.isRemoved())
                .toList();
        if (active.isEmpty()) {
            missing.add("At least one part");
        }
        for (Part part : active) {
            PartRevision current = revisions.findByPartIdAndRevision(part.getId(), part.getCurrentRevision())
                    .orElse(null);
            if (current == null) {
                continue;
            }
            String label = part.label() + " " + current.getName();
            if (current.getQuantity() == null || current.getQuantity() <= 0) {
                missing.add(label + ": quantity");
            }
            if (!selections.fillsMaterial() && (current.getMaterial() == null || current.getMaterial().isBlank())) {
                missing.add(label + ": material");
            }
            selections.missing(current.getSelections()).forEach(item -> missing.add(label + ": " + item));
            boolean drawing = files.findByRevisionIdOrderByAddedAt(current.getId()).stream()
                    .anyMatch(file -> file.getKind() == RevisionFile.Kind.DRAWING_2D);
            if (!drawing) {
                missing.add(label + ": 2D drawing");
            }
        }
        return missing.isEmpty() ? GateResult.pass() : GateResult.fail(code, message, missing);
    }

    /**
     * What stops the RFQ going to vendors besides released drawings (gate rfq-parts-reviewed, ST-16.1): every
     * part reviewed at its current revision, a vendor description and required skills on each part vendors will
     * quote, and at least one such part.
     */
    @Transactional(readOnly = true)
    GateResult vendorReadiness(UUID rfqId) {
        List<Part> active = parts.findByRfqIdOrderByPosition(rfqId).stream().filter(part -> !part.isRemoved())
                .toList();
        Map<UUID, PartReview> byPart = new HashMap<>();
        reviews.findByPartIdIn(active.stream().map(Part::getId).toList())
                .forEach(review -> byPart.put(review.getPartId(), review));
        List<String> missing = new ArrayList<>();
        int quotable = 0;
        for (Part part : active) {
            PartReview review = byPart.get(part.getId());
            if (review == null) {
                missing.add(part.label() + ": engineering review");
                continue;
            }
            if (review.getRevision() != part.getCurrentRevision()) {
                missing.add(part.label() + ": review of revision " + part.getCurrentRevision());
                continue;
            }
            if (review.getFeasibility() == PartReview.Feasibility.NOT_FEASIBLE) {
                continue;
            }
            quotable++;
            if (review.getVendorDescription() == null) {
                missing.add(part.label() + ": description for vendors");
            }
            if (review.requiredSkills().isEmpty()) {
                missing.add(part.label() + ": required skills");
            }
        }
        if (!active.isEmpty() && missing.isEmpty() && quotable == 0) {
            return GateResult.fail("NO_FEASIBLE_PART", "Every part is marked not feasible: there is nothing for "
                    + "vendors to quote");
        }
        return missing.isEmpty() ? GateResult.pass() : GateResult.fail("PARTS_NOT_REVIEWED",
                "Review every part before vendors are invited", missing);
    }

    static BusinessException notFound() {
        return new BusinessException("RFQ_NOT_FOUND", HttpStatus.NOT_FOUND, "RFQ not found");
    }

    private static BusinessException fileNotUsable() {
        return new BusinessException("FILE_NOT_USABLE", HttpStatus.BAD_REQUEST,
                "Upload the file again: it is missing, unfinished or belongs elsewhere");
    }
}

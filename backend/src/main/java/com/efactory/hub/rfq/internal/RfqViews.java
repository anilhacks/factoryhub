package com.efactory.hub.rfq.internal;

import com.efactory.hub.documents.FileInfo;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the RFQ API returns. Nothing here names a vendor (FR-CF-02): RFQs are seen by customers and staff. */
final class RfqViews {

    private RfqViews() {
    }

    @Schema(requiredProperties = {"id", "source", "status", "statusName", "title", "companyName", "partCount",
            "createdAt"})
    record RfqSummary(UUID id, String leadNumber, String source, String status, String statusName, String title,
            String companyName, UUID customerId, int partCount, RfqPerson engineer, RfqPerson salesOwner,
            Instant reviewDueAt, Instant submittedAt, Instant createdAt) {
    }

    @Schema(requiredProperties = {"id", "name"})
    record RfqPerson(UUID id, String name) {
    }

    @Schema(requiredProperties = {"companyName"})
    record RfqClient(String companyName, String gstin, String contactName, String contactEmail, String contactMobile) {
    }

    /** The customer an enquiry belongs to, and whether it may have RFQs reviewed now (ST-08.3). */
    @Schema(requiredProperties = {"id", "companyName", "statusName", "rfqAllowed", "rfqMissing"})
    record RfqLinkedCustomer(UUID id, String companyName, String leadNumber, String customerNumber,
            String statusName, boolean rfqAllowed, String rfqMessage, List<String> rfqMissing) {
    }

    @Schema(requiredProperties = {"kind", "file"})
    record PartFileView(String kind, FileInfo file) {
    }

    @Schema(requiredProperties = {"id", "revision", "name", "files", "selections", "createdAt"})
    record PartRevisionView(UUID id, int revision, String name, String customerPartNumber, String material,
            Integer quantity, String tolerance, String notes, String changeNote, List<PartFileView> files,
            List<PartChoiceView> selections, Instant createdAt, String createdByName) {
    }

    /**
     * A part's choice for one configured selection (D-67).
     *
     * @param labels   the chosen options' labels, level 1 first
     * @param summary  the path as one line, e.g. Metal / Ferrous / Alloy steel / EN19
     * @param complete the path reaches a last level or Other
     */
    @Schema(requiredProperties = {"key", "label", "codes", "labels", "summary", "complete"})
    record PartChoiceView(String key, String label, List<String> codes, List<String> labels, String otherText,
            String summary, boolean complete) {
    }

    /** A configured part selection and its option tree, for the part form and Settings (D-67). */
    @Schema(requiredProperties = {"key", "label", "required", "allowOther", "materialText", "levels", "options"})
    record PartChoiceFieldView(String key, String label, boolean required, boolean allowOther, boolean materialText,
            List<String> levels, List<PartChoiceOptionView> options) {
    }

    @Schema(requiredProperties = {"code", "label", "children"})
    record PartChoiceOptionView(String code, String label, List<PartChoiceOptionView> children) {
    }

    /**
     * The engineer's review of a part (ST-16.1), for staff only: null in customer views.
     *
     * @param current the review is of the part's current revision
     */
    @Schema(requiredProperties = {"revision", "current", "feasibility", "requiredSkills", "reviewedAt"})
    record PartReviewView(int revision, boolean current, String feasibility, String dfmNotes,
            List<String> requiredSkills, String vendorDescription, String reviewedByName, Instant reviewedAt) {
    }

    @Schema(requiredProperties = {"id", "label", "current", "revisions", "removed"})
    record RfqPartView(UUID id, String label, PartRevisionView current, List<PartRevisionView> revisions,
            boolean removed, PartReviewView review) {
    }

    @Schema(requiredProperties = {"toStatus", "toStatusName", "changedAt"})
    record RfqHistoryEntry(String fromStatus, String toStatus, String toStatusName, String reason, Instant changedAt,
            String changedByName) {
    }

    /**
     * One RFQ with everything a customer or staff page shows.
     *
     * @param editable  details and parts may be edited in place (before engineering)
     * @param revisable parts change only by new revisions (in engineering)
     * @param missing   what stops the RFQ going to engineering now
     * @param canReview the caller may record part reviews now (staff)
     * @param reviewMissing what the engineering review still lacks before quoting (staff, in review)
     * @param openQueries open query threads
     */
    @Schema(requiredProperties = {"id", "source", "status", "statusName", "title", "client", "parts", "history",
            "actions", "editable", "revisable", "missing", "canAssign", "canLinkCustomer", "canReview",
            "reviewMissing", "openQueries", "createdAt"})
    record RfqDetail(UUID id, String leadNumber, String source, String status, String statusName, String title,
            String requirements, RfqClient client, RfqLinkedCustomer customer, String poNumber, FileInfo poFile,
            RfqPerson engineer, RfqPerson salesOwner, Instant reviewDueAt, Instant submittedAt,
            List<RfqPartView> parts, List<RfqHistoryEntry> history, List<String> actions, boolean editable,
            boolean revisable, List<String> missing, boolean canAssign, boolean canLinkCustomer, boolean canReview,
            List<String> reviewMissing, long openQueries, Instant createdAt) {
    }

    @Schema(requiredProperties = {"userId", "name", "openReviews"})
    record RfqEngineerChoice(UUID userId, String name, long openReviews) {
    }

    @Schema(requiredProperties = {"id", "companyName", "statusName"})
    record RfqCustomerChoice(UUID id, String companyName, String leadNumber, String customerNumber, String gstin,
            String statusName) {
    }

    // ---- Queries (ST-16.2, ST-16.3) ----------------------------------------------------------------------

    @Schema(requiredProperties = {"x", "y", "width", "height"})
    record RfqMarkupArea(double x, double y, double width, double height) {
    }

    /** Rectangles on one page of a drawing of the RFQ; the message is the comment (D-46). */
    @Schema(requiredProperties = {"fileId", "fileName", "page", "areas"})
    record RfqMarkup(UUID fileId, String fileName, int page, List<RfqMarkupArea> areas) {
    }

    /** @param side STAFF (factoryHub) or CUSTOMER */
    @Schema(requiredProperties = {"id", "side", "body", "sentAt"})
    record RfqQueryMessageView(UUID id, String side, String authorName, String body, FileInfo attachment,
            RfqMarkup markup, Instant sentAt) {
    }

    /**
     * @param awaiting STAFF or CUSTOMER: whose reply the open thread waits for; null when closed
     * @param overdue  open and waiting more than the query SLA (D-46)
     */
    @Schema(requiredProperties = {"id", "subject", "status", "raisedSide", "raisedAt", "overdue", "messages",
            "mayReply", "mayClose", "mayReopen"})
    record RfqQueryView(UUID id, UUID partId, String partLabel, String subject, String status, String raisedSide,
            String raisedByName, Instant raisedAt, Instant answeredAt, String awaiting, Instant waitingSince,
            boolean overdue, Instant closedAt, String closedByName, List<RfqQueryMessageView> messages,
            boolean mayReply, boolean mayClose, boolean mayReopen) {
    }

    /** The RFQ's threads with their counts and response times (ST-16.3). */
    @Schema(requiredProperties = {"queries", "open", "closed", "overdue", "mayRaise", "overdueAfterHours"})
    record RfqQueries(List<RfqQueryView> queries, int open, int closed, int overdue, Double averageResponseHours,
            Double oldestOpenHours, boolean mayRaise, long overdueAfterHours) {
    }

    /** One engineer's queries over the RFQs assigned to them (ST-16.3). */
    @Schema(requiredProperties = {"engineer", "open", "awaitingUs", "awaitingCustomer", "overdue", "closed"})
    record RfqQueryMetrics(RfqPerson engineer, int open, int awaitingUs, int awaitingCustomer, int overdue,
            int closed, Double averageResponseHours, Double oldestOpenHours) {
    }

    @Schema(requiredProperties = {"width", "height"})
    record RfqPageSize(float width, float height) {
    }

    @Schema(requiredProperties = {"code", "name"})
    record RfqSkillChoice(String code, String name) {
    }
}

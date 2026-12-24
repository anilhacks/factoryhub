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

    @Schema(requiredProperties = {"id", "revision", "name", "files", "createdAt"})
    record PartRevisionView(UUID id, int revision, String name, String customerPartNumber, String material,
            Integer quantity, String tolerance, String notes, String changeNote, List<PartFileView> files,
            Instant createdAt, String createdByName) {
    }

    @Schema(requiredProperties = {"id", "label", "current", "revisions", "removed"})
    record RfqPartView(UUID id, String label, PartRevisionView current, List<PartRevisionView> revisions, boolean removed) {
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
     */
    @Schema(requiredProperties = {"id", "source", "status", "statusName", "title", "client", "parts", "history",
            "actions", "editable", "revisable", "missing", "canAssign", "canLinkCustomer", "createdAt"})
    record RfqDetail(UUID id, String leadNumber, String source, String status, String statusName, String title,
            String requirements, RfqClient client, RfqLinkedCustomer customer, String poNumber, FileInfo poFile,
            RfqPerson engineer, RfqPerson salesOwner, Instant reviewDueAt, Instant submittedAt,
            List<RfqPartView> parts, List<RfqHistoryEntry> history, List<String> actions, boolean editable,
            boolean revisable, List<String> missing, boolean canAssign, boolean canLinkCustomer, Instant createdAt) {
    }

    @Schema(requiredProperties = {"userId", "name", "openReviews"})
    record RfqEngineerChoice(UUID userId, String name, long openReviews) {
    }

    @Schema(requiredProperties = {"id", "companyName", "statusName"})
    record RfqCustomerChoice(UUID id, String companyName, String leadNumber, String customerNumber, String gstin,
            String statusName) {
    }
}

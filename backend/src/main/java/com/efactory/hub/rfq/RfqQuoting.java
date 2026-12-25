package com.efactory.hub.rfq;

import java.util.List;
import java.util.UUID;

/**
 * What the Quotation module needs of an RFQ to send it to vendors and close it (EP-17).
 */
public interface RfqQuoting {

    /**
     * The parts vendors quote on, in part order: reviewed, still on the RFQ and not marked not feasible. Carries
     * no client identity (FR-OR-04): the engineer's description replaces the customer's part name, number and
     * notes. No permission check: callers decide who sees it.
     */
    List<VendorPart> vendorParts(UUID rfqId);

    /**
     * Performs an enquiry action of the signed-in staff user, send-to-vendors, no-quote or mark-lost, with the
     * engine's permission and gate checks, the RFQ's timeline and the audit log. No-quote tells the client. Returns
     * the new status. Runs in the caller's transaction.
     */
    String move(UUID rfqId, String action, String reason);

    /**
     * Performs a SYSTEM action another module decides on: send-quote or followed-up (Quotation, EP-18) or win
     * when an order is confirmed (Order, ST-19.2). The caller has already checked who may do it. Returns the new
     * status.
     */
    String moveAsSystem(UUID rfqId, String action, String reason);

    /** The RFQ as a quotation needs it, with the client's details. No permission check: callers decide. */
    QuotingRfq rfq(UUID rfqId);

    /**
     * The client's own view of the parts still on the RFQ, current revision, in part order (for the customer's
     * quotation). No permission check.
     */
    List<ClientPart> clientParts(UUID rfqId);

    /** Emails the client: the RFQ's contact and the customer's company editors. */
    void tellClient(UUID rfqId, String subject, String body);

    /**
     * @param number the Lead Number, or "Draft RFQ"
     */
    record QuotingRfq(UUID id, String number, String title, String status, UUID customerId, String companyName,
            String contactName, String contactEmail, String poNumber, UUID salesOwnerId, UUID engineerUserId) {
    }

    record ClientPart(UUID partId, String label, int revision, String name, String customerPartNumber,
            String material, Integer quantity) {
    }

    /** Emails the RFQ's engineer and Sales owner, for example when a vendor quotes or declines. */
    void tellEngineering(UUID rfqId, String subject, String body);

    /** The RFQ's status code, for example SENT_TO_VENDORS; RFQ_NOT_FOUND (404) if there is none. */
    String status(UUID rfqId);

    /**
     * @param label        P-01, P-02 ...
     * @param description  the engineer's description for vendors
     * @param feasibility  FEASIBLE or FEASIBLE_WITH_CHANGES
     * @param requiredSkills skill tag codes a vendor needs
     * @param fileIds      original files on any revision of the part, to place their anonymised copies
     */
    record VendorPart(UUID partId, String label, int revision, String description, Integer quantity, String material,
            String tolerance, String feasibility, List<String> requiredSkills, List<UUID> fileIds) {
    }
}

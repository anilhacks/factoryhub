package com.efactory.hub.documents;

/**
 * What a file is for. Each purpose has its own rules in {@code factoryhub.files.purposes}: bucket, who
 * may upload and read it, allowed types and size (D-27).
 */
public enum FilePurpose {
    /** Customer KYC documents (FR-CO-02). */
    CUSTOMER_KYC,
    /** Vendor application documents (FR-VO-01, FR-VO-02). */
    VENDOR_DOCUMENT,
    /** Customer NDA and MSA: the generated document and the signed copy (FR-CO-07, D-31). */
    CUSTOMER_AGREEMENT,
    /** A template rendered with sample data for an admin to check (ST-03.4). */
    TEMPLATE_PREVIEW,
    /** Time-stamped site photos taken by the auditor (FR-VO-05, FR-VO-07). Kept in the evidence bucket. */
    AUDIT_EVIDENCE,
    /** Papers collected in an audit: certificates, FAI reports, sample job drawings (FR-VO-10, FR-VO-11). */
    AUDIT_DOCUMENT,
    /** Reports the platform compiles from an audit, such as the pre-qualification report (FR-VO-08). */
    AUDIT_REPORT,
    /** Vendor NDA, SLA, QAP and confidentiality policy: the generated document and the signed copy (FR-VO-14). */
    VENDOR_AGREEMENT,
    /** Drawings, models, BOMs and specs a customer attaches to an RFQ (FR-CO-10). Originals bucket. */
    RFQ_FILE,
    /** The same, attached by factoryHub staff to an enquiry or a revision (FR-OR-01, ST-14.4). Originals bucket. */
    ENQUIRY_FILE,
    /** A copy an engineer cleaned by hand (DWG, DXF, STEP), before the server checks it into the anonymised bucket. */
    ANONYMISATION_SOURCE,
    /**
     * Anonymised drawings, the only files vendors may ever receive (FR-OR-04, FR-CF-01). Written by the server
     * alone, through {@link AnonymisedStore}, into the anonymised bucket.
     */
    ANONYMISED_DRAWING,
    /**
     * A quotation sent to a client (ST-18.2), made by the server from the quotation template. Belongs to the
     * customer, so only that customer and staff may download it.
     */
    CUSTOMER_QUOTATION,
    /** The client's purchase order against an accepted quotation (ST-19.1), uploaded on the customer portal. */
    CUSTOMER_PO,
    /** A vendor's photo with a production stage update (ST-21.1). Staff only: never shown to the client (D-61). */
    PRODUCTION_PHOTO
}

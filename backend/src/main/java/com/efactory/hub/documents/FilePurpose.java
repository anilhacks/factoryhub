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
    VENDOR_AGREEMENT
}

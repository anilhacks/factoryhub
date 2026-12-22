package com.efactory.hub.documents;

/**
 * What a file is for. Each purpose has its own rules in {@code factoryhub.files.purposes}: bucket, who
 * may upload and read it, allowed types and size (D-27).
 */
public enum FilePurpose {
    /** Customer KYC documents (FR-CO-02). */
    CUSTOMER_KYC,
    /** Vendor application documents (FR-VO-01, FR-VO-02). */
    VENDOR_DOCUMENT
}

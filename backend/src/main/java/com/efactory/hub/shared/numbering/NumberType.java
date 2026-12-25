package com.efactory.hub.shared.numbering;

/**
 * Kinds of business number and the sequence each draws from. Add a constant when a module needs a
 * new number (Quotation, Order, Ref No.) and create its sequence in that module's migration.
 */
public enum NumberType {

    /*
     * Lead Numbers by where the lead came from (D-44), each with its own sequence counting from 1:
     * LEAD-SGN-000001, LEAD-ENQ-000001, LEAD-RFQ-000001. The prefix keeps them apart.
     */
    /** A customer who signed up on the portal (FR-CO-01). */
    LEAD_SIGNUP("customer.signup_lead_seq", "Lead Number: sign-up", "A company that signed up on the customer portal"),
    /** An enquiry Sales captured for a client (ST-14.1). */
    LEAD_ENQUIRY("rfq.enquiry_lead_seq", "Lead Number: Sales enquiry", "An enquiry Sales captured for a client"),
    /** An RFQ a customer submitted on the portal (ST-14.3). */
    LEAD_RFQ("rfq.rfq_lead_seq", "Lead Number: portal RFQ", "An RFQ a customer submitted on the portal"),
    /** Customer ID, issued at activation (ST-08.4, D-30). */
    CUSTOMER("customer.customer_number_seq", "Customer ID", "Issued when a customer account is activated"),
    /** Vendor ID, issued at activation (FR-VO-16, D-35). */
    VENDOR("vendor.vendor_number_seq", "Vendor ID", "Issued when a vendor is activated"),
    /** eFactory Ref No., the only name vendors know an RFQ by (FR-OR-04, ST-15.1); no customer data in it. */
    REF("anon.ref_number_seq", "Ref No.", "The only name vendors know an RFQ by; issued when the RFQ enters review"),
    /** Quotation Number (ST-18.2, D-52): revisions keep it and add -R1, -R2. */
    QUOTATION("quote.quotation_number_seq", "Quotation Number",
            "Issued when an enquiry's first quotation is sent; revisions add -R1, -R2"),
    /** Order Number (ST-19.2, D-57), issued when Sales confirms the client's order. */
    ORDER("orders.order_number_seq", "Order Number", "Issued when Sales confirms a client's order"),
    /** Vendor PO Number (ST-20.2, D-57); the vendor sees it with the Ref No. only. */
    VENDOR_PO("orders.vendor_po_number_seq", "Vendor PO Number", "Issued with each purchase order to a vendor"),
    /** NCR Number (ST-22.5, D-65), issued when an inspection fails. */
    NCR("quality.ncr_number_seq", "NCR Number", "Issued when a hold-point inspection fails");

    private final String sequence;
    private final String label;
    private final String usedFor;

    NumberType(String sequence, String label, String usedFor) {
        this.sequence = sequence;
        this.label = label;
        this.usedFor = usedFor;
    }

    public String sequence() {
        return sequence;
    }

    /** Name shown in Settings. */
    public String label() {
        return label;
    }

    /** What the number is issued for, shown in Settings. */
    public String usedFor() {
        return usedFor;
    }
}

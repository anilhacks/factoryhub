package com.efactory.hub.shared.numbering;

/**
 * Kinds of business number and the sequence each draws from. Add a constant when a module needs a
 * new number (Quotation, Order, Ref No.) and create its sequence in that module's migration.
 */
public enum NumberType {

    LEAD("customer.lead_number_seq"),
    /** Customer ID, issued at activation (ST-08.4, D-30). */
    CUSTOMER("customer.customer_number_seq"),
    VENDOR("vendor.vendor_number_seq"),
    /** eFactory Ref No., the only name vendors know an RFQ by (FR-OR-04, ST-15.1); no customer data in it. */
    REF("anon.ref_number_seq");

    private final String sequence;

    NumberType(String sequence) {
        this.sequence = sequence;
    }

    public String sequence() {
        return sequence;
    }
}

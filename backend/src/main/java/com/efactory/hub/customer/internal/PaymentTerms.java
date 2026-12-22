package com.efactory.hub.customer.internal;

/** Standard payment terms a customer accepts before ordering (FR-CO-06, D-32); credit terms come with ST-07.4. */
public enum PaymentTerms {
    /** Full payment before work starts. */
    ADVANCE,
    /** Part payment with the order, the balance at agreed milestones before dispatch. */
    MILESTONE
}

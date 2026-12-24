package com.efactory.hub.customer;

import com.efactory.hub.workflow.GateResult;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What other modules may read about a customer: the RFQ & engineering module uses it to link enquiries to a
 * customer (FR-OR-01) and to apply the RFQ gate (ST-08.3). Read-only; staff-facing details only.
 */
public interface CustomerDirectory {

    Optional<CustomerCard> find(UUID customerId);

    /** A customer whose GSTIN equals {@code gstin}, or one of whose contacts has {@code email}. */
    Optional<CustomerCard> match(String gstin, String email);

    /** Customers whose company name, Lead Number, Customer ID or GSTIN contains {@code text}, at most 20. */
    List<CustomerCard> search(String text);

    /** The RFQ gate: KYC verified, NDA and MSA in force, account active (ST-08.3). */
    GateResult rfqAccess(UUID customerId);

    /**
     * @param status     workflow status code, for example ACCOUNT_ACTIVE
     * @param contactName primary contact
     * @param email      primary contact's email
     */
    record CustomerCard(UUID id, String companyName, String leadNumber, String customerNumber, String gstin,
            String location, String status, String statusName, String contactName, String email, String mobile,
            UUID rmUserId) {
    }
}

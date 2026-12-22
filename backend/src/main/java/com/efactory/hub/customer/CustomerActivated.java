package com.efactory.hub.customer;

import java.util.UUID;

/**
 * A customer's account was activated and its Customer ID issued (FR-CO-08, ST-08.4). For ERP and CRM
 * sync once O-01 names the systems, and for anything that starts with an active customer.
 */
public record CustomerActivated(UUID customerId, String customerNumber, String companyName, UUID activatedBy) {
}

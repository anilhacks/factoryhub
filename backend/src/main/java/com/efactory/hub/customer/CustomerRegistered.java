package com.efactory.hub.customer;

import java.util.UUID;

/**
 * A customer company signed up and became a Lead (FR-CO-01, FR-CO-01a, ST-05.3).
 *
 * @param invitedBy      the factoryHub user who invited them, or null for self-registration
 * @param possibleDuplicate true when a company with a similar name exists and Sales should check
 */
public record CustomerRegistered(UUID customerId, String leadNumber, String companyName, UUID invitedBy,
        boolean possibleDuplicate) {
}

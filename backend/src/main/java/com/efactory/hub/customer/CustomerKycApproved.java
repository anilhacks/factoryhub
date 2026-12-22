package com.efactory.hub.customer;

import java.util.UUID;

/** A customer's KYC was verified (FR-CO-03); the profile and agreements steps can follow. */
public record CustomerKycApproved(UUID customerId, String leadNumber, UUID approvedBy) {
}

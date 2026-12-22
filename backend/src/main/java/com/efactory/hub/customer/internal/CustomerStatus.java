package com.efactory.hub.customer.internal;

/**
 * Customer lifecycle (requirements 4.1). Changes only through the actions in {@code workflows.yml}
 * (workflow customer-onboarding).
 */
public enum CustomerStatus {
    LEAD,
    KYC_SUBMITTED,
    KYC_REJECTED,
    KYC_VERIFIED,
    PROFILED,
    AGREEMENTS_PENDING,
    ACCOUNT_ACTIVE,
    FIRST_ORDER_IN_PROGRESS,
    ACTIVE_VERIFIED_PARTNER,
    SUSPENDED,
    BLACKLISTED
}

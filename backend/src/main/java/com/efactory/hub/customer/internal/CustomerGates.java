package com.efactory.hub.customer.internal;

import com.efactory.hub.workflow.Gate;
import com.efactory.hub.workflow.GateResult;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/** Gates the Customer module owns (ST-02.2); named in {@code workflows.yml} or called by other modules. */
@Configuration(proxyBeanMethods = false)
class CustomerGates {

    /** Everything the checklist asks for is there (FR-CO-02). */
    @Bean
    Gate customerKycComplete(CustomerRepository customers, KycRules rules) {
        return gate("customer-kyc-complete", recordId -> {
            Customer customer = customers.findById(recordId).orElseThrow();
            List<String> missing = rules.missing(customer);
            return missing.isEmpty() ? GateResult.pass()
                    : GateResult.fail("KYC_INCOMPLETE", "Complete the KYC checklist first", missing);
        });
    }

    /** The reviewer decided every document (needed to return KYC for correction). */
    @Bean
    Gate customerKycReviewed(KycRules rules) {
        return gate("customer-kyc-reviewed", recordId -> {
            List<String> undecided = rules.undecided(recordId);
            return undecided.isEmpty() ? GateResult.pass()
                    : GateResult.fail("KYC_REVIEW_INCOMPLETE", "Approve or reject every document first", undecided);
        });
    }

    /** Every document approved and GSTIN and PAN active (FR-CO-03). */
    @Bean
    Gate customerKycApproved(CustomerRepository customers, KycRules rules) {
        return gate("customer-kyc-approved", recordId -> {
            List<String> undecided = rules.undecided(recordId);
            if (!undecided.isEmpty()) {
                return GateResult.fail("KYC_REVIEW_INCOMPLETE", "Approve or reject every document first", undecided);
            }
            if (!rules.rejected(recordId).isEmpty()) {
                return GateResult.fail("KYC_DOCUMENT_REJECTED", "A document is rejected: return the KYC instead");
            }
            Customer customer = customers.findById(recordId).orElseThrow();
            List<String> missing = rules.missing(customer);
            if (!missing.isEmpty()) {
                return GateResult.fail("KYC_INCOMPLETE", "The KYC is incomplete", missing);
            }
            if (!"ACTIVE".equals(customer.getGstinCheckStatus()) || !"ACTIVE".equals(customer.getPanCheckStatus())) {
                return GateResult.fail("TAX_ID_NOT_VERIFIED", "GSTIN and PAN must both be verified as active");
            }
            return GateResult.pass();
        });
    }

    /** The customer has a needs profile with at least one process (FR-CO-04). */
    @Bean
    Gate customerNeedsProfileComplete(AccountRules rules) {
        return gate("customer-needs-profile-complete", recordId -> rules.hasNeedsProfile(recordId)
                ? GateResult.pass()
                : GateResult.fail("NEEDS_PROFILE_MISSING", "Save the customer's needs profile first"));
    }

    /** Everything activation needs (ST-08.4, D-32). */
    @Bean
    Gate customerReadyToActivate(CustomerRepository customers, AccountRules rules) {
        return gate("customer-ready-to-activate", recordId -> {
            Customer customer = customers.findById(recordId).orElseThrow();
            List<String> missing = rules.activationMissing(customer);
            return missing.isEmpty() ? GateResult.pass()
                    : GateResult.fail("ACTIVATION_INCOMPLETE", "The account cannot be activated yet", missing);
        });
    }

    /**
     * Hard gate for the RFQ module (FR-WF-02, ST-08.3, D-29): no RFQ before KYC is verified and the NDA
     * and MSA are signed, verified and in force.
     */
    @Bean
    Gate customerMayRaiseRfq(CustomerRepository customers, AccountRules rules) {
        return gate("customer-may-raise-rfq", recordId -> rules.rfqAccess(customers.findById(recordId).orElse(null)));
    }

    private static Gate gate(String name, java.util.function.Function<java.util.UUID, GateResult> check) {
        return new Gate() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public GateResult check(java.util.UUID recordId) {
                return check.apply(recordId);
            }
        };
    }
}

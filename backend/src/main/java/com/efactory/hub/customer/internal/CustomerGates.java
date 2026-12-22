package com.efactory.hub.customer.internal;

import com.efactory.hub.workflow.Gate;
import com.efactory.hub.workflow.GateResult;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Gates the Customer module owns (ST-02.2); named in {@code workflows.yml} or called by other modules. */
@Configuration(proxyBeanMethods = false)
class CustomerGates {

    /** Customer statuses from which RFQs may be raised: KYC verified and agreements signed (FR-WF-02). */
    static final Set<CustomerStatus> MAY_RAISE_RFQ = EnumSet.of(CustomerStatus.ACCOUNT_ACTIVE,
            CustomerStatus.FIRST_ORDER_IN_PROGRESS, CustomerStatus.ACTIVE_VERIFIED_PARTNER);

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

    /**
     * Hard gate for the RFQ module (FR-WF-02): no RFQ before KYC and NDA/MSA. Agreements (EP-08) are not
     * built yet, so only customers whose account is active, which needs both, pass.
     */
    @Bean
    Gate customerMayRaiseRfq(CustomerRepository customers) {
        return gate("customer-may-raise-rfq", recordId -> {
            CustomerStatus status = customers.findById(recordId).map(Customer::getStatus).orElse(null);
            if (status != null && MAY_RAISE_RFQ.contains(status)) {
                return GateResult.pass();
            }
            if (status == null || EnumSet.of(CustomerStatus.LEAD, CustomerStatus.KYC_SUBMITTED,
                    CustomerStatus.KYC_REJECTED).contains(status)) {
                return GateResult.fail("KYC_NOT_COMPLETE", "RFQs open once the customer's KYC is verified");
            }
            if (status == CustomerStatus.SUSPENDED || status == CustomerStatus.BLACKLISTED) {
                return GateResult.fail("CUSTOMER_NOT_ACTIVE", "This customer account is not active");
            }
            return GateResult.fail("AGREEMENTS_NOT_SIGNED", "RFQs open once the NDA and MSA are signed");
        });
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

package com.efactory.hub.rfq.internal;

import com.efactory.hub.workflow.Gate;
import com.efactory.hub.workflow.GateResult;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.UUID;

/** Gates the RFQ & engineering module owns; each is checked on the RFQ. */
@Configuration(proxyBeanMethods = false)
class RfqGates {

    /** Complete parts, and a customer who may raise RFQs: KYC, NDA and MSA (FR-WF-02, ST-08.3). */
    @Bean
    Gate rfqReadyForReview(RfqRules rules) {
        return new Gate() {
            @Override
            public String name() {
                return "rfq-ready-for-review";
            }

            @Override
            public GateResult check(UUID recordId) {
                return rules.readiness(recordId);
            }
        };
    }

    /** Every part reviewed, with what vendors need to quote it (ST-16.1, ST-17.2). */
    @Bean
    Gate rfqPartsReviewed(RfqRules rules) {
        return new Gate() {
            @Override
            public String name() {
                return "rfq-parts-reviewed";
            }

            @Override
            public GateResult check(UUID recordId) {
                return rules.vendorReadiness(recordId);
            }
        };
    }
}

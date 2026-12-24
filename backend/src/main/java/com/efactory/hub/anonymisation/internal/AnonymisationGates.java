package com.efactory.hub.anonymisation.internal;

import com.efactory.hub.workflow.Gate;
import com.efactory.hub.workflow.GateResult;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.UUID;

/** Gates the Anonymisation module owns; each is checked on the RFQ (ST-02.2). */
@Configuration(proxyBeanMethods = false)
class AnonymisationGates {

    @Bean
    Gate rfqDrawingsReleased(ReleaseGate gate) {
        return new Gate() {
            @Override
            public String name() {
                return "rfq-drawings-released";
            }

            @Override
            public GateResult check(UUID rfqId) {
                return gate.check(rfqId);
            }
        };
    }
}

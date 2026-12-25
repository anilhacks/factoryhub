package com.efactory.hub.logistics.internal;

import com.efactory.hub.workflow.Gate;
import com.efactory.hub.workflow.GateResult;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.UUID;

/** The dispatch gate (FR-WF-02, ST-24.2), named in {@code workflows.yml} on the order's dispatch action. */
@Configuration(proxyBeanMethods = false)
class DispatchGates {

    /**
     * Inspection passed and QC documents approved, required payment met, and the client's clearance. The service
     * is looked up on use: it reaches the workflow engine, which holds the gates.
     */
    @Bean
    Gate orderDispatchReady(ObjectProvider<DispatchService> dispatch) {
        return new Gate() {
            @Override
            public String name() {
                return DispatchService.GATE;
            }

            @Override
            public GateResult check(UUID orderId) {
                List<String> missing = dispatch.getObject().missing(orderId);
                return missing.isEmpty() ? GateResult.pass() : GateResult.fail("DISPATCH_NOT_READY",
                        "The order cannot be dispatched yet", missing);
            }
        };
    }
}

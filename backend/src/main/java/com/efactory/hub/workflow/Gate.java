package com.efactory.hub.workflow;

import java.util.UUID;

/**
 * A named check that must pass before an action (ST-02.2, FR-WF-02), for example "no RFQ before KYC and
 * NDA/MSA". The module that owns the record implements it as a bean; actions name it in
 * {@code workflows.yml}, and other modules call {@link WorkflowEngine#requireGate}.
 */
public interface Gate {

    /** Name used in {@code workflows.yml}, for example {@code customer-kyc-complete}. */
    String name();

    GateResult check(UUID recordId);
}

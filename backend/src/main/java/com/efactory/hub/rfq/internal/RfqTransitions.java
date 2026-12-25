package com.efactory.hub.rfq.internal;

import com.efactory.hub.iam.Caller;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.numbering.BusinessNumbers;
import com.efactory.hub.shared.numbering.NumberType;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

/**
 * Moves an RFQ through the enquiry workflow: the engine checks the action, then the status, timeline and audit
 * log are written here. Callers send their own emails.
 */
@Component
class RfqTransitions {

    private final RfqRepository rfqs;
    private final RfqStatusHistoryRepository history;
    private final WorkflowEngine workflow;
    private final BusinessNumbers numbers;
    private final AuditTrail audit;

    RfqTransitions(RfqRepository rfqs, RfqStatusHistoryRepository history, WorkflowEngine workflow,
            BusinessNumbers numbers, AuditTrail audit) {
        this.rfqs = rfqs;
        this.history = history;
        this.workflow = workflow;
        this.numbers = numbers;
        this.audit = audit;
    }

    /** An action of the signed-in user; returns the new status. */
    RfqStatus move(Rfq rfq, String action, String reason) {
        return apply(rfq, workflow.perform(RfqRules.WORKFLOW, action, RfqRules.ref(rfq), rfq.getStatus().name(),
                reason), reason);
    }

    /** A SYSTEM action, such as queries-opened; returns the new status. */
    RfqStatus moveAsSystem(Rfq rfq, String action, String reason) {
        return apply(rfq, workflow.performAsSystem(RfqRules.WORKFLOW, action, RfqRules.ref(rfq),
                rfq.getStatus().name(), reason), reason);
    }

    private RfqStatus apply(Rfq rfq, String newStatus, String reason) {
        RfqStatus from = rfq.getStatus();
        RfqStatus to = RfqStatus.valueOf(newStatus);
        Map<String, Object> before = rfq.auditView();
        rfq.moveTo(to);
        if (rfq.getLeadNumber() == null) {
            rfq.leadNumber(numbers.next(NumberType.LEAD_RFQ));
        }
        rfqs.save(rfq);
        history.save(new RfqStatusHistory(rfq.getId(), from, to, reason, Instant.now(),
                Caller.userId().orElse(null)));
        audit.record("RFQ_STATUS_CHANGED", "rfq", rfq.getId(), rfq.getCustomerId(), before, rfq.auditView());
        return to;
    }
}

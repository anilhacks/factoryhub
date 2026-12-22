package com.efactory.hub.customer.internal;

import com.efactory.hub.iam.Caller;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.workflow.RecordRef;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

/**
 * Moves a customer through the customer-onboarding workflow (ST-02.1): the engine checks the action and
 * its gates, then the status, its history row and the audit entry are written together.
 */
@Component
class CustomerTransitions {

    static final String WORKFLOW = "customer-onboarding";

    private final WorkflowEngine workflow;
    private final CustomerStatusHistoryRepository history;
    private final AuditTrail audit;

    CustomerTransitions(WorkflowEngine workflow, CustomerStatusHistoryRepository history, AuditTrail audit) {
        this.workflow = workflow;
        this.history = history;
        this.audit = audit;
    }

    void move(Customer customer, String action, String reason) {
        CustomerStatus from = customer.getStatus();
        CustomerStatus to = CustomerStatus.valueOf(workflow.perform(WORKFLOW, action, ref(customer), from.name(),
                reason));
        Instant now = Instant.now();
        Map<String, Object> before = customer.kycAuditView();
        customer.moveTo(to, now);
        history.save(new CustomerStatusHistory(customer.getId(), from, to, reason, now, Caller.requireUserId()));
        audit.record("CUSTOMER_STATUS_CHANGED", "customer", customer.getId(), customer.getId(), before,
                customer.kycAuditView());
    }

    static RecordRef ref(Customer customer) {
        String number = customer.getCustomerNumber() != null ? customer.getCustomerNumber() : customer.getLeadNumber();
        return new RecordRef(customer.getId(), customer.getId(), number + " · " + customer.getCompanyName(),
                "/backoffice/customers/" + customer.getId());
    }
}

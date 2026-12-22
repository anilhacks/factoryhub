package com.efactory.hub.vendor.internal;

import com.efactory.hub.iam.Caller;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

/**
 * Moves a vendor through the vendor-onboarding workflow: the engine checks the action, its permission
 * and gates, then the status, its history row and the audit entry are written together.
 */
@Component
class VendorTransitions {

    private final WorkflowEngine workflow;
    private final VendorStatusHistoryRepository history;
    private final AuditTrail audit;

    VendorTransitions(WorkflowEngine workflow, VendorStatusHistoryRepository history, AuditTrail audit) {
        this.workflow = workflow;
        this.history = history;
        this.audit = audit;
    }

    VendorStatus move(Vendor vendor, String action, String reason) {
        VendorStatus from = vendor.getStatus();
        String cleanReason = reason == null || reason.isBlank() ? null : reason.trim();
        VendorStatus to = VendorStatus.valueOf(workflow.perform(VendorApplicationService.WORKFLOW, action,
                VendorApplicationService.ref(vendor), from.name(), cleanReason));
        Instant now = Instant.now();
        Map<String, Object> before = vendor.applicationAuditView();
        vendor.moveTo(to, now);
        history.save(new VendorStatusHistory(vendor.getId(), from, to, cleanReason, now, Caller.requireUserId()));
        audit.record("VENDOR_STATUS_CHANGED", "vendor", vendor.getId(), vendor.getId(), before,
                vendor.applicationAuditView());
        return to;
    }
}

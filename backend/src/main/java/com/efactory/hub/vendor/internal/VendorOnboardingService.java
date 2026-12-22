package com.efactory.hub.vendor.internal;

import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.vendor.VendorJobRules;
import com.efactory.hub.vendor.VendorOnboarding;
import com.efactory.hub.workflow.GateResult;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The vendor as other modules see it during validation, and the pilot rule for live jobs (D-35). */
@Service
class VendorOnboardingService implements VendorOnboarding, VendorJobRules {

    private final VendorRepository vendors;
    private final MachineRepository machines;
    private final SkillTagRepository skills;
    private final TierRepository tiers;
    private final VendorRules rules;
    private final VendorTransitions transitions;
    private final WorkflowEngine workflow;
    private final AuditTrail audit;
    private final UserDirectory directory;
    private final NotificationSender notifications;
    private final VendorValidationProperties properties;

    VendorOnboardingService(VendorRepository vendors, MachineRepository machines, SkillTagRepository skills,
            TierRepository tiers, VendorRules rules, VendorTransitions transitions, WorkflowEngine workflow,
            AuditTrail audit, UserDirectory directory, NotificationSender notifications,
            VendorValidationProperties properties) {
        this.vendors = vendors;
        this.machines = machines;
        this.skills = skills;
        this.tiers = tiers;
        this.rules = rules;
        this.transitions = transitions;
        this.workflow = workflow;
        this.audit = audit;
        this.directory = directory;
        this.notifications = notifications;
        this.properties = properties;
    }

    @Override
    @Transactional(readOnly = true)
    public VendorSnapshot vendor(UUID vendorId) {
        Vendor vendor = find(vendorId);
        Set<UUID> chosen = Set.copyOf(rules.skillIds(vendorId));
        List<String> skillNames = skills.findAllByOrderBySortOrderAscNameAsc().stream()
                .filter(skill -> chosen.contains(skill.getId())).map(SkillTag::getName).toList();
        String tierName = vendor.getTierId() == null ? null
                : tiers.findById(vendor.getTierId()).map(Tier::getName).orElse(null);
        var ref = VendorApplicationService.ref(vendor);
        return new VendorSnapshot(vendor.getId(), vendor.getCompanyName(), vendor.getLegalName(), vendor.getGstin(),
                vendor.getPan(), vendor.getFactoryAddress(), vendor.getFactoryCity(), vendor.getFactoryState(),
                vendor.getFactoryPincode(), vendor.getFactoryLocation(), vendor.getStatus().name(),
                workflow.statusName(VendorApplicationService.WORKFLOW, vendor.getStatus().name()), tierName,
                skillNames, vendor.getGstinCheckStatus(), vendor.getPanCheckStatus(), vendor.getNameMatchScore(),
                vendor.getScreeningNote(), vendor.getApplicationSubmittedAt(), vendor.getScreenedAt(),
                vendor.getVendorNumber(), ref.label(), ref.link());
    }

    @Override
    @Transactional(readOnly = true)
    public List<MachineSnapshot> machines(UUID vendorId) {
        return machines.findByVendorIdOrderByCreatedAt(vendorId).stream()
                .map(machine -> new MachineSnapshot(machine.getId(), machine.getMachineType(), machine.getMake(),
                        machine.getModel(), machine.getQuantity(), machine.getBedSize(), machine.getPrecisionNote(),
                        machine.getClaimStatus(), machine.getClaimNote()))
                .toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String move(UUID vendorId, String action, String reason) {
        return transitions.move(find(vendorId), action, reason).name();
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> availableActions(UUID vendorId) {
        Vendor vendor = find(vendorId);
        return workflow.availableActions(VendorApplicationService.WORKFLOW, VendorApplicationService.ref(vendor),
                vendor.getStatus().name());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordMachineResults(UUID vendorId, List<MachineResult> results) {
        Map<UUID, MachineResult> byMachine = new LinkedHashMap<>();
        results.forEach(result -> byMachine.put(result.machineId(), result));
        Instant now = Instant.now();
        for (Machine machine : machines.findByVendorIdOrderByCreatedAt(vendorId)) {
            MachineResult result = byMachine.get(machine.getId());
            Map<String, Object> before = machine.auditView();
            if (result == null) {
                machine.auditResult(false, null, null, null, now);
            } else {
                machine.auditResult(result.verified(), result.precision(), result.calibrationStatus(),
                        result.calibrationDue(), now);
            }
            audit.record("VENDOR_MACHINE_AUDITED", "vendor", vendorId, vendorId, before, machine.auditView());
        }
    }

    @Override
    public void tellVendor(UUID vendorId, String subject, String body) {
        directory.companyEditors(vendorId).forEach(contact -> {
            EmailMessage message = new EmailMessage(contact.email(), subject, "Hello " + contact.displayName()
                    + ",\n\n" + body);
            AfterCommit.run(() -> notifications.send(message));
        });
    }

    @Override
    @Transactional(readOnly = true)
    public GateResult mayTakeLiveJob(UUID vendorId, boolean lowRiskJob, int liveJobsHeld) {
        VendorStatus status = vendors.findById(vendorId).map(Vendor::getStatus).orElse(null);
        if (status == null || !VendorGates.APPROVED_FOR_JOBS.contains(status)) {
            return GateResult.fail("VENDOR_NOT_APPROVED", "This vendor is not approved for live jobs");
        }
        if (status == VendorStatus.APPROVED_ACTIVE_VENDOR) {
            return GateResult.pass();
        }
        if (!lowRiskJob) {
            return GateResult.fail("PILOT_JOB_NOT_LOW_RISK",
                    "This is a pilot vendor: it may take only jobs marked low-risk until its first order passes inspection");
        }
        if (liveJobsHeld >= properties.pilot().maxLiveJobs()) {
            return GateResult.fail("PILOT_LIMIT_REACHED", "This pilot vendor already holds "
                    + liveJobsHeld + " live job" + (liveJobsHeld == 1 ? "" : "s") + "; the limit is "
                    + properties.pilot().maxLiveJobs());
        }
        return GateResult.pass();
    }

    private Vendor find(UUID vendorId) {
        return vendors.findById(vendorId).orElseThrow(() -> new BusinessException("VENDOR_NOT_FOUND",
                HttpStatus.NOT_FOUND, "Vendor not found"));
    }
}

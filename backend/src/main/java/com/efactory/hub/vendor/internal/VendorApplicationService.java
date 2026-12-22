package com.efactory.hub.vendor.internal;

import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.Files;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.text.NameMatch;
import com.efactory.hub.shared.text.Normalise;
import com.efactory.hub.shared.text.SearchTerms;
import com.efactory.hub.shared.verification.TaxIdVerifier;
import com.efactory.hub.shared.verification.TaxIdVerifier.TaxIdResult;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.vendor.internal.VendorViews.ApplicationInput;
import com.efactory.hub.vendor.internal.VendorViews.ApplicationView;
import com.efactory.hub.vendor.internal.VendorViews.ContactInput;
import com.efactory.hub.vendor.internal.VendorViews.MachineInput;
import com.efactory.hub.vendor.internal.VendorViews.VendorDetail;
import com.efactory.hub.vendor.internal.VendorViews.VendorSummary;
import com.efactory.hub.workflow.RecordRef;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The full vendor application (ST-09.6, ST-09.2), its completeness check (ST-09.3) and desk screening
 * (ST-09.4, ST-09.5). The vendor fills in company, factory and bank details, contacts, machines and
 * documents, then submits. An incomplete application goes to Documents Incomplete with the list of what
 * is missing; a complete one opens a desk-screening task. The screener checks GSTIN and PAN, accepts or
 * queries each machine claim, tags core skills, sets a preliminary tier, and then completes screening,
 * returns the application to the vendor, or rejects it.
 */
@Service
class VendorApplicationService {

    static final String WORKFLOW = "vendor-onboarding";

    private final VendorRepository vendors;
    private final VendorContactRepository contacts;
    private final VendorStatusHistoryRepository history;
    private final DocumentRequirementRepository requirements;
    private final VendorDocumentRepository documents;
    private final MachineRepository machines;
    private final SkillTagRepository skills;
    private final TierRepository tiers;
    private final VendorRules rules;
    private final VendorViews views;
    private final Files files;
    private final TaxIdVerifier taxIds;
    private final WorkflowEngine workflow;
    private final AuditTrail audit;
    private final UserDirectory directory;
    private final NotificationSender notifications;

    VendorApplicationService(VendorRepository vendors, VendorContactRepository contacts,
            VendorStatusHistoryRepository history, DocumentRequirementRepository requirements,
            VendorDocumentRepository documents, MachineRepository machines, SkillTagRepository skills,
            TierRepository tiers, VendorRules rules, VendorViews views, Files files, TaxIdVerifier taxIds,
            WorkflowEngine workflow, AuditTrail audit, UserDirectory directory, NotificationSender notifications) {
        this.vendors = vendors;
        this.contacts = contacts;
        this.history = history;
        this.requirements = requirements;
        this.documents = documents;
        this.machines = machines;
        this.skills = skills;
        this.tiers = tiers;
        this.rules = rules;
        this.views = views;
        this.files = files;
        this.taxIds = taxIds;
        this.workflow = workflow;
        this.audit = audit;
        this.directory = directory;
        this.notifications = notifications;
    }

    // ---- The vendor's own application ----------------------------------------------------------------

    @Transactional(readOnly = true)
    public ApplicationView myApplication() {
        return views.application(ownVendor());
    }

    @Transactional
    public ApplicationView saveApplication(ApplicationInput input) {
        Vendor vendor = editableVendor();
        Map<String, Object> before = vendor.applicationAuditView();
        vendor.updateApplication(clean(input.legalName()), upper(input.pan()), upper(input.udyamNumber()),
                clean(input.factoryAddress()), clean(input.factoryCity()), clean(input.factoryState()),
                compact(input.factoryPincode()), clean(input.bankAccountName()), compact(input.bankAccountNumber()),
                upper(input.bankIfsc()), clean(input.bankName()));
        audit.record("VENDOR_APPLICATION_SAVED", "vendor", vendor.getId(), vendor.getId(), before,
                vendor.applicationAuditView());
        return views.application(vendor);
    }

    /** Replaces the further contacts; the primary contact who registered stays. */
    @Transactional
    public ApplicationView replaceContacts(List<ContactInput> input) {
        Vendor vendor = editableVendor();
        List<VendorContact> existing = contacts.findByVendorIdOrderByPrimaryDescNameAsc(vendor.getId());
        List<VendorContact> further = existing.stream().filter(contact -> !contact.isPrimary()).toList();
        String before = contactSummary(further);
        contacts.deleteAll(further);
        contacts.flush();
        List<VendorContact> added = (input == null ? List.<ContactInput>of() : input).stream()
                .map(contact -> new VendorContact(vendor.getId(), contact.name().trim(),
                        Normalise.email(contact.email()), Normalise.indianMobile(contact.mobile()), false)
                        .withDesignation(clean(contact.designation())))
                .toList();
        contacts.saveAll(added);
        audit.record("VENDOR_CONTACTS_CHANGED", "vendor", vendor.getId(), vendor.getId(), Map.of("contacts", before),
                Map.of("contacts", contactSummary(added)));
        return views.application(vendor);
    }

    @Transactional
    public ApplicationView attachDocument(String requirementCode, UUID fileId) {
        Vendor vendor = editableVendor();
        DocumentRequirement requirement = requirements.findByCode(requirementCode)
                .filter(DocumentRequirement::isActive)
                .orElseThrow(() -> new BusinessException("DOCUMENT_ITEM_UNKNOWN", HttpStatus.NOT_FOUND,
                        "No such document"));
        FileInfo file = files.requireUsable(fileId, FilePurpose.VENDOR_DOCUMENT, vendor.getId());
        VendorDocument document = documents.findByVendorIdAndRequirementCode(vendor.getId(), requirement.getCode())
                .orElse(null);
        Map<String, Object> before = document == null ? null : document.auditView();
        if (document == null) {
            document = new VendorDocument(vendor.getId(), requirement.getCode());
        }
        document.replaceFile(file, Caller.requireUserId(), Instant.now());
        documents.save(document);
        audit.record("VENDOR_DOCUMENT_UPLOADED", "vendor", vendor.getId(), vendor.getId(), before,
                document.auditView());
        return views.application(vendor);
    }

    @Transactional
    public ApplicationView addMachines(List<MachineInput> input) {
        Vendor vendor = editableVendor();
        for (MachineInput machineInput : input) {
            Machine machine = new Machine(vendor.getId());
            apply(machine, machineInput);
            machines.save(machine);
            audit.record("MACHINE_ADDED", "vendor", vendor.getId(), vendor.getId(), null, machine.auditView());
        }
        return views.application(vendor);
    }

    @Transactional
    public ApplicationView updateMachine(UUID machineId, MachineInput input) {
        Vendor vendor = editableVendor();
        Machine machine = ownMachine(vendor, machineId);
        Map<String, Object> before = machine.auditView();
        apply(machine, input);
        audit.record("MACHINE_CHANGED", "vendor", vendor.getId(), vendor.getId(), before, machine.auditView());
        return views.application(vendor);
    }

    @Transactional
    public ApplicationView removeMachine(UUID machineId) {
        Vendor vendor = editableVendor();
        Machine machine = ownMachine(vendor, machineId);
        audit.record("MACHINE_REMOVED", "vendor", vendor.getId(), vendor.getId(), machine.auditView(), null);
        machines.delete(machine);
        machines.flush();
        return views.application(vendor);
    }

    /**
     * Submits the application (FR-VO-02). If anything is missing the vendor moves to Documents Incomplete
     * and is told what is missing; otherwise a desk-screening task opens.
     */
    @Transactional
    public ApplicationView submit() {
        Vendor vendor = editableVendor();
        List<String> missing = rules.missing(vendor);
        if (!missing.isEmpty()) {
            move(vendor, workflow.performAsSystem(WORKFLOW, "mark-incomplete", ref(vendor), vendor.getStatus().name(),
                    "Missing: " + String.join("; ", missing)), "Missing: " + String.join("; ", missing),
                    Caller.requireUserId());
            vendor.incomplete(missing);
            tellVendor(vendor, "Your factoryHub application is incomplete", """
                    Your application to work with factoryHub is missing the following:

                    %s

                    Sign in to factoryHub to complete it and submit again.
                    """.formatted(missing.stream().map(item -> "- " + item).collect(Collectors.joining("\n"))));
            return views.application(vendor);
        }
        String to = workflow.perform(WORKFLOW, "submit-application", ref(vendor), vendor.getStatus().name(), null);
        move(vendor, to, "Application submitted", Caller.requireUserId());
        vendor.submitted(Instant.now());
        machines.findByVendorIdOrderByCreatedAt(vendor.getId()).stream()
                .filter(machine -> Machine.QUERIED.equals(machine.getClaimStatus()))
                .forEach(machine -> machine.review(Machine.PENDING, machine.getClaimNote(), null, null));
        return views.application(vendor);
    }

    // ---- Back office: desk screening -------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<VendorSummary> list(VendorStatus status, String text) {
        requireStaffView();
        SearchTerms search = SearchTerms.of(text);
        List<Vendor> found = search != null ? vendors.search(status, search.like(), search.digits())
                : status == null ? vendors.findAllByOrderByCreatedAtDesc()
                : vendors.findByStatusOrderByCreatedAtDesc(status);
        return found.stream().map(views::summary).toList();
    }

    @Transactional(readOnly = true)
    public VendorDetail detail(UUID vendorId) {
        requireStaffView();
        return views.detail(vendor(vendorId));
    }

    @Transactional
    public VendorDetail checkTaxIds(UUID vendorId) {
        Vendor vendor = screenable(vendorId);
        TaxIdResult gstin = taxIds.verifyGstin(vendor.getGstin());
        TaxIdResult pan = vendor.getPan() == null ? null : taxIds.verifyPan(vendor.getPan());
        int score = Stream.of(gstin.legalName(), pan == null ? null : pan.legalName())
                .map(name -> NameMatch.score(vendor.getLegalName() == null ? vendor.getCompanyName()
                        : vendor.getLegalName(), name))
                .min(Integer::compare).orElse(0);
        Map<String, Object> before = vendor.applicationAuditView();
        vendor.recordTaxIdCheck(gstin.status().name(), gstin.legalName(), pan == null ? null : pan.status().name(),
                pan == null ? null : pan.legalName(), score, Instant.now());
        audit.record("VENDOR_TAX_IDS_CHECKED", "vendor", vendor.getId(), vendor.getId(), before,
                vendor.applicationAuditView());
        return views.detail(vendor);
    }

    @Transactional
    public VendorDetail reviewMachine(UUID vendorId, UUID machineId, boolean accept, String note) {
        Vendor vendor = screenable(vendorId);
        Machine machine = ownMachine(vendor, machineId);
        String cleanNote = clean(note);
        if (!accept && cleanNote == null) {
            throw new BusinessException("REASON_REQUIRED", HttpStatus.BAD_REQUEST,
                    "Say what needs checking so the vendor can answer");
        }
        Map<String, Object> before = machine.auditView();
        machine.review(accept ? Machine.ACCEPTED : Machine.QUERIED, cleanNote, Caller.requireUserId(), Instant.now());
        audit.record(accept ? "MACHINE_CLAIM_ACCEPTED" : "MACHINE_CLAIM_QUERIED", "vendor", vendor.getId(),
                vendor.getId(), before, machine.auditView());
        return views.detail(vendor);
    }

    /** Core skills and preliminary tier (ST-09.5), saved as the screener goes. */
    @Transactional
    public VendorDetail saveScreening(UUID vendorId, List<UUID> skillIds, UUID tierId, String note) {
        Vendor vendor = screenable(vendorId);
        List<UUID> chosen = skillIds == null ? List.of() : skillIds.stream().distinct().toList();
        for (UUID skillId : chosen) {
            skills.findById(skillId).filter(SkillTag::isActive).orElseThrow(() -> new BusinessException(
                    "SKILL_UNKNOWN", HttpStatus.BAD_REQUEST, "Unknown skill"));
        }
        if (tierId != null) {
            tiers.findById(tierId).filter(Tier::isActive).orElseThrow(() -> new BusinessException("TIER_UNKNOWN",
                    HttpStatus.BAD_REQUEST, "Unknown tier"));
        }
        Map<String, Object> before = vendor.applicationAuditView();
        before.put("skills", rules.skillIds(vendor.getId()));
        rules.replaceSkills(vendor.getId(), chosen);
        vendor.screening(tierId, clean(note));
        Map<String, Object> after = vendor.applicationAuditView();
        after.put("skills", chosen);
        audit.record("VENDOR_SCREENING_SAVED", "vendor", vendor.getId(), vendor.getId(), before, after);
        return views.detail(vendor);
    }

    @Transactional
    public VendorDetail completeScreening(UUID vendorId) {
        Vendor vendor = screenable(vendorId);
        String to = workflow.perform(WORKFLOW, "complete-desk-screening", ref(vendor), vendor.getStatus().name(),
                null);
        move(vendor, to, null, Caller.requireUserId());
        vendor.screened(Caller.requireUserId(), Instant.now());
        tellVendor(vendor, "Your factoryHub application passed desk screening", """
                Thank you. factoryHub has completed the desk screening of %s.

                Vendor Management will contact you to arrange a visit to your factory.
                """.formatted(vendor.getCompanyName()));
        return views.detail(vendor);
    }

    @Transactional
    public VendorDetail returnToVendor(UUID vendorId, String reason) {
        Vendor vendor = screenable(vendorId);
        String to = workflow.perform(WORKFLOW, "return-application", ref(vendor), vendor.getStatus().name(), reason);
        move(vendor, to, clean(reason), Caller.requireUserId());
        vendor.returned(clean(reason));
        tellVendor(vendor, "Your factoryHub application needs changes", """
                factoryHub has looked at your application and needs the following before it can continue:

                %s

                Sign in to factoryHub to update your application and submit it again.
                """.formatted(clean(reason)));
        return views.detail(vendor);
    }

    @Transactional
    public VendorDetail reject(UUID vendorId, String reason) {
        requireScreener();
        Vendor vendor = vendor(vendorId);
        String to = workflow.perform(WORKFLOW, "reject-application", ref(vendor), vendor.getStatus().name(), reason);
        move(vendor, to, clean(reason), Caller.requireUserId());
        vendor.rejected(clean(reason));
        tellVendor(vendor, "Your factoryHub application", """
                Thank you for applying to work with factoryHub. We are unable to take your application forward:

                %s
                """.formatted(clean(reason)));
        return views.detail(vendor);
    }

    // ---- Helpers -------------------------------------------------------------------------------------

    private void move(Vendor vendor, String toStatus, String reason, UUID by) {
        VendorStatus from = vendor.getStatus();
        VendorStatus to = VendorStatus.valueOf(toStatus);
        Instant now = Instant.now();
        Map<String, Object> before = vendor.applicationAuditView();
        vendor.moveTo(to, now);
        history.save(new VendorStatusHistory(vendor.getId(), from, to, reason, now, by));
        audit.record("VENDOR_STATUS_CHANGED", "vendor", vendor.getId(), vendor.getId(), before,
                vendor.applicationAuditView());
    }

    static RecordRef ref(Vendor vendor) {
        String prefix = vendor.getVendorNumber() == null ? "" : vendor.getVendorNumber() + " · ";
        return new RecordRef(vendor.getId(), vendor.getId(), prefix + vendor.getCompanyName() + " · " + vendor.getGstin(),
                "/backoffice/vendors/" + vendor.getId());
    }

    private void tellVendor(Vendor vendor, String subject, String body) {
        directory.companyEditors(vendor.getId()).forEach(contact -> {
            EmailMessage message = new EmailMessage(contact.email(), subject, "Hello " + contact.displayName()
                    + ",\n\n" + body);
            AfterCommit.run(() -> notifications.send(message));
        });
    }

    private static void apply(Machine machine, MachineInput input) {
        machine.update(input.machineType().trim(), input.make().trim(), clean(input.model()), input.quantity(),
                clean(input.bedSize()), clean(input.precision()));
    }

    private Machine ownMachine(Vendor vendor, UUID machineId) {
        return machines.findById(machineId).filter(machine -> machine.getVendorId().equals(vendor.getId()))
                .orElseThrow(() -> new BusinessException("MACHINE_NOT_FOUND", HttpStatus.NOT_FOUND,
                        "Machine not found"));
    }

    private static String contactSummary(List<VendorContact> list) {
        return list.stream().map(contact -> contact.getName() + " <" + contact.getEmail() + ">")
                .collect(Collectors.joining(", "));
    }

    private Vendor ownVendor() {
        UUID tenant = Caller.requireTenant(Audience.VENDOR);
        return vendors.findById(tenant).orElseThrow(Caller::forbidden);
    }

    private Vendor editableVendor() {
        Caller.requirePermission(Permissions.COMPANY_EDIT);
        Vendor vendor = ownVendor();
        if (!vendor.isApplicationOpen()) {
            throw new BusinessException("APPLICATION_LOCKED", HttpStatus.CONFLICT,
                    "Your application has been submitted and cannot be changed now");
        }
        return vendor;
    }

    private Vendor screenable(UUID vendorId) {
        requireScreener();
        Vendor vendor = vendor(vendorId);
        if (!vendor.isAwaitingScreening()) {
            throw new BusinessException("NOT_AWAITING_SCREENING", HttpStatus.CONFLICT,
                    "This application is not waiting for desk screening");
        }
        return vendor;
    }

    private Vendor vendor(UUID vendorId) {
        return vendors.findById(vendorId).orElseThrow(() -> new BusinessException("VENDOR_NOT_FOUND",
                HttpStatus.NOT_FOUND, "Vendor not found"));
    }

    private static void requireStaffView() {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requireAnyPermission(Permissions.VENDOR_VIEW, Permissions.VENDOR_SCREEN);
    }

    private static void requireScreener() {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(Permissions.VENDOR_SCREEN);
    }

    static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String upper(String value) {
        String clean = clean(value);
        return clean == null ? null : clean.toUpperCase(Locale.ROOT).replace(" ", "");
    }

    private static String compact(String value) {
        String clean = clean(value);
        return clean == null ? null : clean.replace(" ", "");
    }
}

package com.efactory.hub.vendor.internal;

import com.efactory.hub.documents.DocumentTemplates;
import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.Files;
import com.efactory.hub.documents.GeneratedDocument;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.numbering.BusinessNumbers;
import com.efactory.hub.shared.numbering.NumberType;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.vendor.VendorApproved;
import com.efactory.hub.vendor.internal.VendorValidationViews.CommercialsView;
import com.efactory.hub.vendor.internal.VendorValidationViews.MyOnboardingView;
import com.efactory.hub.workflow.WorkflowEngine;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Commercials, agreements and activation of a vendor (ST-12.1 to ST-12.4, ST-12.6): the rate card and its
 * benchmark, the four agreements generated from templates and signed by upload (D-36), the Vendor ID and
 * the pilot status that follows activation (D-35).
 */
@Service
class VendorValidationService {

    static final List<String> ESCALATE = List.of("FACTORY_HUB_ADMIN");
    static final String UNSIGNED_TASK = "vendor-agreements-unsigned";
    private static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final Set<VendorStatus> RATES_OPEN = EnumSet.of(VendorStatus.TECHNICALLY_APPROVED,
            VendorStatus.COMMERCIALS_AGREED, VendorStatus.AGREEMENT_ON_HOLD);
    private static final Set<VendorStatus> RENEWABLE = EnumSet.of(VendorStatus.AGREEMENTS_SIGNED, VendorStatus.ACTIVE,
            VendorStatus.PILOT_ORDER, VendorStatus.APPROVED_ACTIVE_VENDOR);

    private final VendorRepository vendors;
    private final VendorContactRepository contacts;
    private final RateCardRepository rateCards;
    private final RateCardLines lines;
    private final VendorAgreementRepository agreements;
    private final VendorValidationRules rules;
    private final VendorValidationViews views;
    private final VendorTransitions transitions;
    private final VendorOnboardingService onboarding;
    private final DocumentTemplates templates;
    private final Files files;
    private final WorkflowEngine workflow;
    private final AuditTrail audit;
    private final BusinessNumbers numbers;
    private final ApplicationEventPublisher events;
    private final VendorValidationProperties properties;

    VendorValidationService(VendorRepository vendors, VendorContactRepository contacts, RateCardRepository rateCards,
            RateCardLines lines, VendorAgreementRepository agreements, VendorValidationRules rules,
            VendorValidationViews views, VendorTransitions transitions, VendorOnboardingService onboarding,
            DocumentTemplates templates, Files files, WorkflowEngine workflow, AuditTrail audit,
            BusinessNumbers numbers, ApplicationEventPublisher events, VendorValidationProperties properties) {
        this.vendors = vendors;
        this.contacts = contacts;
        this.rateCards = rateCards;
        this.lines = lines;
        this.agreements = agreements;
        this.rules = rules;
        this.views = views;
        this.transitions = transitions;
        this.onboarding = onboarding;
        this.templates = templates;
        this.files = files;
        this.workflow = workflow;
        this.audit = audit;
        this.numbers = numbers;
        this.events = events;
        this.properties = properties;
    }

    // ---- Back office -----------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public CommercialsView commercials(UUID vendorId) {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requireAnyPermission(Permissions.VENDOR_VIEW, Permissions.VENDOR_MANAGE);
        return views.commercials(vendor(vendorId));
    }

    /** ST-12.1: hourly rates by machine type, material handling, capacity and payment terms. */
    @Transactional
    public CommercialsView saveRateCard(UUID vendorId, RateCardInput input) {
        requireManager();
        Caller.requirePermission(Permissions.VENDOR_RATES);
        Vendor vendor = vendor(vendorId);
        if (!RATES_OPEN.contains(vendor.getStatus())) {
            throw new BusinessException("RATES_NOT_OPEN", HttpStatus.CONFLICT,
                    "Rates are agreed after the technical approval and before activation");
        }
        List<RateCardLines.Line> newLines = input.rates().stream()
                .map(rate -> new RateCardLines.Line(rate.machineType().trim(), rate.hourlyRate()))
                .toList();
        if (newLines.stream().map(line -> line.machineType().toLowerCase(Locale.ROOT)).distinct().count()
                != newLines.size()) {
            throw new BusinessException("RATE_DUPLICATE", HttpStatus.BAD_REQUEST,
                    "Give each machine type one hourly rate");
        }
        RateCard card = rateCards.findByVendorId(vendorId).orElse(null);
        Map<String, Object> before = card == null ? null : withLines(card);
        if (card == null) {
            card = new RateCard(vendorId);
        }
        card.update(input.materialHandlingCost(), clean(input.materialHandlingNote()), input.capacityHoursPerMonth(),
                clean(input.capacityNote()), input.paymentTermsDays(), clean(input.paymentTermsNote()),
                clean(input.notes()));
        rateCards.saveAndFlush(card);
        lines.replace(card.getId(), newLines);
        audit.record("VENDOR_RATE_CARD_SAVED", "vendor", vendorId, vendorId, before, withLines(card));
        return views.commercials(vendor);
    }

    @Transactional
    public CommercialsView agreeCommercials(UUID vendorId) {
        requireManager();
        Vendor vendor = vendor(vendorId);
        transitions.move(vendor, "agree-commercials", null);
        return views.commercials(vendor);
    }

    /** ST-12.2: generates the four agreements and puts the vendor on hold until all are signed (ST-12.3). */
    @Transactional
    public CommercialsView sendAgreements(UUID vendorId) {
        requireManager();
        Vendor vendor = vendor(vendorId);
        transitions.move(vendor, "send-agreements", null);
        for (VendorAgreement.Kind kind : VendorAgreement.Kind.values()) {
            generate(vendor, kind, 1);
        }
        workflow.openTask(VendorApplicationService.WORKFLOW, VendorApplicationService.ref(vendor), UNSIGNED_TASK,
                "Vendor agreements not yet signed", Permissions.VENDOR_MANAGE,
                properties.agreements().escalateAfter(), ESCALATE);
        onboarding.tellVendor(vendorId, "Please sign your factoryHub agreements", """
                factoryHub has prepared the mutual NDA, the service level agreement, the quality assurance plan
                and the confidentiality policy for %s.

                Sign in to factoryHub, open Agreements, download each one, sign it and upload the signed copy.
                Your portal opens for RFQs once all four are signed and checked.
                """.formatted(vendor.getCompanyName()));
        return views.commercials(vendor);
    }

    @Transactional
    public CommercialsView decide(UUID vendorId, UUID agreementId, VendorAgreementDecisionInput input) {
        requireManager();
        Vendor vendor = vendor(vendorId);
        VendorAgreement agreement = agreement(vendorId, agreementId);
        if (agreement.getStatus() != VendorAgreement.Status.SIGNED) {
            throw new BusinessException("AGREEMENT_NOT_SIGNED", HttpStatus.CONFLICT,
                    "There is no signed copy waiting to be checked");
        }
        UUID by = Caller.requireUserId();
        Instant now = Instant.now();
        Map<String, Object> before = agreement.auditView();
        if (input.approve()) {
            LocalDate from = input.validFrom() != null ? input.validFrom() : VendorValidationRules.today();
            LocalDate until = input.validUntil() != null ? input.validUntil()
                    : from.plus(properties.agreements().validity());
            if (!until.isAfter(from)) {
                throw new BusinessException("VALIDITY_INVALID", HttpStatus.BAD_REQUEST,
                        "The end date must be after the start date");
            }
            agreement.verified(from, until, by, now);
            audit.record("VENDOR_AGREEMENT_VERIFIED", "vendor", vendorId, vendorId, before, agreement.auditView());
            for (VendorAgreement older : agreements.findByVendorIdOrderByKindAscRevisionDesc(vendorId)) {
                if (older.getKind() == agreement.getKind() && older.getRevision() < agreement.getRevision()
                        && (older.getStatus() == VendorAgreement.Status.VERIFIED
                                || older.getStatus() == VendorAgreement.Status.EXPIRED)) {
                    Map<String, Object> olderBefore = older.auditView();
                    older.superseded();
                    audit.record("VENDOR_AGREEMENT_SUPERSEDED", "vendor", vendorId, vendorId, olderBefore,
                            older.auditView());
                }
            }
            workflow.closeTasks(vendorId, renewTask(agreement.getKind()), "Renewed");
        } else {
            String reason = clean(input.reason());
            if (reason == null) {
                throw new BusinessException("REASON_REQUIRED", HttpStatus.BAD_REQUEST,
                        "Say what is wrong with the signed copy so the vendor can correct it");
            }
            agreement.rejected(reason, by, now);
            audit.record("VENDOR_AGREEMENT_REJECTED", "vendor", vendorId, vendorId, before, agreement.auditView());
            onboarding.tellVendor(vendorId, "Your signed " + agreement.getKind().title() + " needs correction", """
                    factoryHub could not accept the signed %s of %s:

                    %s

                    Sign in to factoryHub, open Agreements and upload a corrected signed copy.
                    """.formatted(agreement.getKind().title(), vendor.getCompanyName(), reason));
        }
        agreements.flush();
        if (agreements.findByVendorIdOrderByKindAscRevisionDesc(vendorId).stream()
                .noneMatch(found -> found.getStatus() == VendorAgreement.Status.SIGNED)) {
            workflow.closeTasks(vendorId, "check-vendor-agreements", "Checked");
        }
        // All four in force: the hold ends (ST-12.3) and activation can follow.
        if (vendor.getStatus() == VendorStatus.AGREEMENT_ON_HOLD && rules.agreementsMissing(vendorId).isEmpty()) {
            transitions.move(vendor, "confirm-agreements", null);
        }
        return views.commercials(vendor);
    }

    @Transactional
    public CommercialsView renew(UUID vendorId, VendorAgreement.Kind kind) {
        requireManager();
        Vendor vendor = vendor(vendorId);
        if (!RENEWABLE.contains(vendor.getStatus())) {
            throw new BusinessException("RENEWAL_NOT_OPEN", HttpStatus.CONFLICT,
                    "Agreements are renewed once they have all been signed");
        }
        VendorAgreement current = rules.current(vendorId).get(kind);
        if (current != null && (current.getStatus() == VendorAgreement.Status.SENT
                || current.getStatus() == VendorAgreement.Status.SIGNED
                || current.getStatus() == VendorAgreement.Status.REJECTED)) {
            throw new BusinessException("RENEWAL_IN_PROGRESS", HttpStatus.CONFLICT,
                    "A new " + kind.title() + " is already waiting to be signed");
        }
        generate(vendor, kind, current == null ? 1 : current.getRevision() + 1);
        onboarding.tellVendor(vendorId, "Please sign your renewed " + kind.title(), """
                factoryHub has prepared a renewed %s for %s.

                Sign in to factoryHub, open Agreements, download it, sign it and upload the signed copy.
                """.formatted(kind.title(), vendor.getCompanyName()));
        return views.commercials(vendor);
    }

    /** ST-12.4: the Vendor ID, the portal opens for RFQs, and the vendor starts as a pilot vendor (ST-12.6). */
    @Transactional
    public CommercialsView activate(UUID vendorId) {
        requireManager();
        Vendor vendor = vendor(vendorId);
        transitions.move(vendor, "activate-vendor", null);
        Map<String, Object> before = vendor.applicationAuditView();
        vendor.issueVendorNumber(numbers.next(NumberType.VENDOR));
        vendors.saveAndFlush(vendor);
        audit.record("VENDOR_ACTIVATED", "vendor", vendorId, vendorId, before, vendor.applicationAuditView());
        events.publishEvent(new VendorApproved(vendorId, vendor.getVendorNumber(), vendor.getCompanyName(),
                Caller.requireUserId()));
        onboarding.tellVendor(vendorId, "Welcome to the factoryHub vendor network", """
                %s is now an active factoryHub vendor. Your Vendor ID is %s.

                You will receive RFQs in the portal with anonymised drawings, identified by a factoryHub Ref No.
                only. Quote, accept purchase orders and upload QC reports there.

                As a new vendor you start with pilot jobs: low-risk orders, until your first order passes
                factoryHub's inspection.
                """.formatted(vendor.getCompanyName(), vendor.getVendorNumber()));
        return views.commercials(vendor);
    }

    // ---- Vendor side ---------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public MyOnboardingView mine() {
        return views.mine(ownVendor());
    }

    @Transactional
    public MyOnboardingView uploadSignedCopy(UUID agreementId, UUID fileId) {
        Vendor vendor = ownVendor();
        Caller.requirePermission(Permissions.COMPANY_EDIT);
        if (!VendorValidationViews.SIGNING_OPEN.contains(vendor.getStatus())) {
            throw new BusinessException("AGREEMENT_LOCKED", HttpStatus.CONFLICT,
                    "Agreements cannot be signed for this account now");
        }
        VendorAgreement agreement = agreement(vendor.getId(), agreementId);
        if (rules.current(vendor.getId()).get(agreement.getKind()) != agreement || !agreement.awaitingSignedCopy()) {
            throw new BusinessException("AGREEMENT_NOT_AWAITING", HttpStatus.CONFLICT,
                    "This agreement is not waiting for a signed copy");
        }
        FileInfo file = files.requireUsable(fileId, FilePurpose.VENDOR_AGREEMENT, vendor.getId());
        Map<String, Object> before = agreement.auditView();
        agreement.signedCopyUploaded(file.id(), Caller.requireUserId(), Instant.now());
        audit.record("VENDOR_AGREEMENT_SIGNED_COPY_UPLOADED", "vendor", vendor.getId(), vendor.getId(), before,
                agreement.auditView());
        workflow.openTask(VendorApplicationService.WORKFLOW, VendorApplicationService.ref(vendor),
                "check-vendor-agreements", "Check signed vendor agreements", Permissions.VENDOR_MANAGE,
                Duration.ofDays(2), ESCALATE);
        return views.mine(vendor);
    }

    // ---- Helpers ---------------------------------------------------------------------------------------

    private void generate(Vendor vendor, VendorAgreement.Kind kind, int revision) {
        String fileName = kind.name() + " - " + vendor.getCompanyName() + (revision > 1 ? " - rev " + revision : "")
                + ".pdf";
        GeneratedDocument document = templates.generate(kind.templateCode(), fields(vendor),
                FilePurpose.VENDOR_AGREEMENT, vendor.getId(), fileName);
        VendorAgreement agreement = agreements.save(new VendorAgreement(vendor.getId(), kind, revision,
                document.templateCode(), document.templateVersion(), document.file().id()));
        audit.record("VENDOR_AGREEMENT_SENT", "vendor", vendor.getId(), vendor.getId(), null, agreement.auditView());
    }

    private Map<String, String> fields(Vendor vendor) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("vendor.legalName", vendor.getLegalName() != null ? vendor.getLegalName() : vendor.getCompanyName());
        fields.put("vendor.companyName", vendor.getCompanyName());
        fields.put("vendor.gstin", vendor.getGstin());
        fields.put("vendor.pan", vendor.getPan());
        fields.put("vendor.factoryAddress", vendor.getFactoryAddress() == null ? vendor.getFactoryLocation()
                : vendor.getFactoryAddress() + ", " + vendor.getFactoryCity() + ", " + vendor.getFactoryState() + " "
                        + vendor.getFactoryPincode());
        contacts.findByVendorIdOrderByPrimaryDescNameAsc(vendor.getId()).stream().findFirst().ifPresent(contact -> {
            fields.put("signatory.name", contact.getName());
            fields.put("signatory.email", contact.getEmail());
        });
        fields.put("agreement.date", LONG_DATE.format(VendorValidationRules.today()));
        fields.put("agreement.validityYears", String.valueOf(properties.agreements().validity().getYears()));
        return fields;
    }

    private Map<String, Object> withLines(RateCard card) {
        Map<String, Object> view = card.auditView();
        view.put("rates", lines.of(card.getId()).stream()
                .map(line -> line.machineType() + ": " + line.hourlyRate()).toList());
        return view;
    }

    static String renewTask(VendorAgreement.Kind kind) {
        return "renew-vendor-" + kind.name().toLowerCase(Locale.ROOT);
    }

    private VendorAgreement agreement(UUID vendorId, UUID agreementId) {
        return agreements.findById(agreementId).filter(found -> found.getVendorId().equals(vendorId))
                .orElseThrow(() -> new BusinessException("AGREEMENT_NOT_FOUND", HttpStatus.NOT_FOUND,
                        "Agreement not found"));
    }

    private Vendor vendor(UUID vendorId) {
        return vendors.findById(vendorId).orElseThrow(() -> new BusinessException("VENDOR_NOT_FOUND",
                HttpStatus.NOT_FOUND, "Vendor not found"));
    }

    private Vendor ownVendor() {
        UUID tenant = Caller.requireTenant(Audience.VENDOR);
        return vendors.findById(tenant).orElseThrow(Caller::forbidden);
    }

    private static void requireManager() {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(Permissions.VENDOR_MANAGE);
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    // ---- Inputs ----------------------------------------------------------------------------------------

    record RateInput(@NotBlank @Size(max = 80) String machineType,
            @NotNull @DecimalMin(value = "0.01") BigDecimal hourlyRate) {
    }

    record RateCardInput(@NotNull @Size(max = 40) List<@Valid RateInput> rates,
            @DecimalMin(value = "0") BigDecimal materialHandlingCost, @Size(max = 500) String materialHandlingNote,
            @Min(1) Integer capacityHoursPerMonth, @Size(max = 500) String capacityNote,
            @Min(0) Integer paymentTermsDays, @Size(max = 500) String paymentTermsNote,
            @Size(max = 2000) String notes) {
    }

    record VendorAgreementDecisionInput(boolean approve, LocalDate validFrom, LocalDate validUntil,
            @Size(max = 1000) String reason) {
    }

    record SignedCopyRequest(@NotNull UUID fileId) {
    }
}

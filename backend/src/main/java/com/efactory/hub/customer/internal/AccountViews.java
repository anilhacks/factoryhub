package com.efactory.hub.customer.internal;

import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.Files;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.workflow.GateResult;
import com.efactory.hub.workflow.WorkflowEngine;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The customer account: onboarding steps, contacts, terms, agreements and RFQ access (EP-07, EP-08). */
@Component
class AccountViews {

    private static final Set<CustomerStatus> TERMS_OPEN = EnumSet.of(CustomerStatus.KYC_VERIFIED,
            CustomerStatus.PROFILED, CustomerStatus.AGREEMENTS_PENDING);
    private static final Set<CustomerStatus> BEFORE_KYC = EnumSet.of(CustomerStatus.LEAD,
            CustomerStatus.KYC_SUBMITTED, CustomerStatus.KYC_REJECTED);

    private final NeedsProfileRepository profiles;
    private final AgreementRepository agreements;
    private final AccountRules rules;
    private final Files files;
    private final UserDirectory directory;
    private final WorkflowEngine workflow;

    AccountViews(NeedsProfileRepository profiles, AgreementRepository agreements, AccountRules rules, Files files,
            UserDirectory directory, WorkflowEngine workflow) {
        this.profiles = profiles;
        this.agreements = agreements;
        this.rules = rules;
        this.files = files;
        this.directory = directory;
        this.workflow = workflow;
    }

    AccountView account(Customer customer) {
        UUID id = customer.getId();
        boolean ownCompany = id.equals(Caller.tenantOf(Audience.CUSTOMER));
        boolean customerEditor = ownCompany && Caller.hasPermission(Permissions.COMPANY_EDIT);
        boolean manager = CustomerLookup.isManager();
        LocalDate today = AccountRules.today();

        NeedsProfileView profile = profiles.findByCustomerId(id).map(found -> new NeedsProfileView(
                found.processList(), found.getOtherProcess(), found.getMaterials(), found.getMonthlyVolume(),
                found.getBatchSize(), found.getTolerances(), found.getNotes())).orElse(null);

        Map<Agreement.Kind, Agreement> current = rules.current(id);
        Map<Agreement.Kind, Agreement> inForce = rules.inForce(id);
        boolean active = AccountRules.MAY_RAISE_RFQ.contains(customer.getStatus());
        List<AgreementView> agreementViews = agreements.findByCustomerIdOrderByKindAscRevisionDesc(id).stream()
                .map(agreement -> {
                    boolean isCurrent = current.get(agreement.getKind()) == agreement;
                    boolean isInForce = inForce.get(agreement.getKind()) == agreement;
                    return new AgreementView(agreement.getId(), agreement.getKind(), agreement.getKind().title(),
                            agreement.getRevision(), agreement.getStatus(), agreement.getTemplateVersion(),
                            agreement.getGeneratedFileId(), fileName(agreement.getGeneratedFileId()),
                            agreement.getSignedFileId(), fileName(agreement.getSignedFileId()),
                            agreement.getSignedUploadedAt(), agreement.getRejectionReason(), agreement.getValidFrom(),
                            agreement.getValidUntil(), isCurrent, isInForce,
                            customerEditor && isCurrent && agreement.awaitingSignedCopy(),
                            manager && agreement.getStatus() == Agreement.Status.SIGNED,
                            manager && isCurrent && active && (agreement.getStatus() == Agreement.Status.VERIFIED
                                    || agreement.getStatus() == Agreement.Status.EXPIRED));
                })
                .toList();

        GateResult rfq = rules.rfqAccess(customer);
        List<String> missing = active ? List.of() : rules.activationMissing(customer);
        return new AccountView(id, customer.getStatus().name(),
                workflow.statusName(CustomerTransitions.WORKFLOW, customer.getStatus().name()),
                customer.getCustomerNumber(), customer.getActivatedAt(), steps(customer, profile != null, inForce),
                profile, contact(customer.getRmUserId()), contact(customer.getEngineerUserId()),
                new PaymentTermsView(customer.getPaymentTerms(), customer.getPaymentTermsAcceptedAt(),
                        customerEditor && TERMS_OPEN.contains(customer.getStatus())),
                agreementViews, missing,
                new RfqAccess(rfq.passed(), rfq.code(), rfq.passed() ? null : rfq.message(), rfq.missing()),
                today, manager);
    }

    private List<Step> steps(Customer customer, boolean profiled, Map<Agreement.Kind, Agreement> inForce) {
        CustomerStatus status = customer.getStatus();
        boolean kycDone = !BEFORE_KYC.contains(status);
        boolean profileDone = profiled && customer.getRmUserId() != null && customer.getEngineerUserId() != null;
        boolean termsDone = customer.getPaymentTerms() != null;
        boolean agreementsDone = inForce.size() == Agreement.Kind.values().length;
        boolean activeDone = customer.getCustomerNumber() != null;
        List<Step> steps = new ArrayList<>();
        steps.add(new Step("KYC", "Company KYC", kycDone ? "DONE" : "CURRENT"));
        steps.add(new Step("PROFILE", "Profile and contacts", profileDone ? "DONE" : kycDone ? "CURRENT" : "TODO"));
        steps.add(new Step("TERMS", "Payment terms", termsDone ? "DONE" : kycDone ? "CURRENT" : "TODO"));
        steps.add(new Step("AGREEMENTS", "NDA and MSA", agreementsDone ? "DONE"
                : status == CustomerStatus.AGREEMENTS_PENDING || activeDone ? "CURRENT" : "TODO"));
        steps.add(new Step("ACTIVE", "Account active", activeDone ? "DONE"
                : status == CustomerStatus.AGREEMENTS_PENDING ? "CURRENT" : "TODO"));
        return steps;
    }

    private StaffContact contact(UUID userId) {
        return directory.find(userId).map(found -> new StaffContact(found.userId(), found.displayName(),
                found.email(), found.mobile())).orElse(null);
    }

    private String fileName(UUID fileId) {
        return fileId == null ? null : files.find(fileId).map(FileInfo::fileName).orElse(null);
    }

    // ---- Views ----------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"customerId", "status", "statusName", "steps", "paymentTerms", "agreements",
            "activationMissing", "rfq", "today", "canManage"})
    record AccountView(UUID customerId, String status, String statusName, String customerNumber, Instant activatedAt,
            List<Step> steps, NeedsProfileView needsProfile, StaffContact relationshipManager, StaffContact engineer,
            PaymentTermsView paymentTerms, List<AgreementView> agreements, List<String> activationMissing,
            RfqAccess rfq, LocalDate today, boolean canManage) {
    }

    @Schema(requiredProperties = {"code", "name", "state"})
    record Step(String code, String name, String state) {
    }

    @Schema(requiredProperties = {"processes"})
    record NeedsProfileView(List<NeedsProfile.Process> processes, String otherProcess, String materials,
            String monthlyVolume, String batchSize, String tolerances, String notes) {
    }

    @Schema(requiredProperties = {"userId", "name", "email"})
    record StaffContact(UUID userId, String name, String email, String mobile) {
    }

    @Schema(requiredProperties = {"editable"})
    record PaymentTermsView(PaymentTerms terms, Instant acceptedAt, boolean editable) {
    }

    @Schema(requiredProperties = {"id", "kind", "title", "revision", "status", "templateVersion", "generatedFileId",
            "current", "inForce", "canUploadSignedCopy", "canDecide", "canRenew"})
    record AgreementView(UUID id, Agreement.Kind kind, String title, int revision, Agreement.Status status,
            int templateVersion, UUID generatedFileId, String generatedFileName, UUID signedFileId,
            String signedFileName, Instant signedUploadedAt, String rejectionReason, LocalDate validFrom,
            LocalDate validUntil, boolean current, boolean inForce, boolean canUploadSignedCopy, boolean canDecide,
            boolean canRenew) {
    }

    @Schema(requiredProperties = {"allowed", "missing"})
    record RfqAccess(boolean allowed, String code, String message, List<String> missing) {
    }
}

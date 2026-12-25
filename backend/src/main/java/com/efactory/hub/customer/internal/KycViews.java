package com.efactory.hub.customer.internal;

import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.workflow.WorkflowEngine;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What the KYC screens show, for the customer and for the back office. */
@Component
class KycViews {

    private final KycRequirementRepository requirements;
    private final CustomerAddressRepository addresses;
    private final CustomerContactRepository contacts;
    private final CustomerStatusHistoryRepository history;
    private final KycRules rules;
    private final WorkflowEngine workflow;
    private final AccountViews accounts;

    KycViews(KycRequirementRepository requirements, CustomerAddressRepository addresses,
            CustomerContactRepository contacts, CustomerStatusHistoryRepository history, KycRules rules,
            WorkflowEngine workflow, AccountViews accounts) {
        this.accounts = accounts;
        this.requirements = requirements;
        this.addresses = addresses;
        this.contacts = contacts;
        this.history = history;
        this.rules = rules;
        this.workflow = workflow;
    }

    KycView kyc(Customer customer) {
        boolean editableStatus = customer.getStatus() == CustomerStatus.LEAD
                || customer.getStatus() == CustomerStatus.KYC_REJECTED;
        boolean editable = editableStatus && Caller.hasPermission(Permissions.COMPANY_EDIT)
                && customer.getId().equals(Caller.tenantOf(com.efactory.hub.iam.Audience.CUSTOMER));
        Map<String, KycDocument> documents = rules.documentsByCode(customer.getId());
        List<ChecklistItem> checklist = requirements.findAllByOrderBySortOrderAscNameAsc().stream()
                .filter(requirement -> requirement.isActive() || documents.containsKey(requirement.getCode()))
                .map(requirement -> {
                    KycDocument document = documents.get(requirement.getCode());
                    boolean canUpload = editable && requirement.isActive() && (document == null
                            || customer.getStatus() == CustomerStatus.LEAD
                            || !KycDocument.APPROVED.equals(document.getStatus()));
                    return new ChecklistItem(requirement.getCode(), requirement.getName(),
                            requirement.getDescription(), requirement.isMandatory(),
                            document == null ? null : document(document), canUpload);
                })
                .toList();
        List<AddressView> addressViews = addresses.findByCustomerIdOrderBySortOrder(customer.getId()).stream()
                .map(address -> new AddressView(AddressKind.valueOf(address.getKind()), address.getAddressLine(),
                        address.getCity(), address.getState(), address.getPincode()))
                .toList();
        return new KycView(customer.getId(), customer.getLeadNumber(), customer.getCustomerNumber(), customer.getCompanyName(),
                customer.getStatus().name(), workflow.statusName(KycService.WORKFLOW, customer.getStatus().name()),
                editable, customer.getLegalName(), customer.getGstin(), customer.getPan(), customer.getCin(),
                addressViews, customer.getBankAccountName(), customer.getBankAccountNumber(), customer.getBankIfsc(),
                customer.getBankName(), checklist, editableStatus ? rules.missing(customer) : List.of(),
                customer.getKycRejectionReason(), customer.getKycSubmittedAt(), customer.getKycVerifiedAt());
    }

    CustomerSummary summary(Customer customer) {
        return new CustomerSummary(customer.getId(), customer.getLeadNumber(), customer.getCompanyName(),
                customer.getStatus().name(), workflow.statusName(KycService.WORKFLOW, customer.getStatus().name()),
                customer.getSource().name(), customer.getLocation(), customer.isDuplicateFlag(),
                customer.getCreatedAt(), customer.getKycSubmittedAt());
    }

    CustomerDetail detail(Customer customer) {
        TaxCheck taxCheck = new TaxCheck(customer.getGstinCheckStatus(), customer.getGstinLegalName(),
                customer.getPanCheckStatus(), customer.getPanLegalName(), customer.getNameMatchScore(),
                customer.getTaxIdsCheckedAt());
        List<CustomerContactView> contactViews = contacts.findByCustomerIdOrderByPrimaryDescNameAsc(customer.getId()).stream()
                .map(contact -> new CustomerContactView(contact.getName(), contact.getEmail(), contact.getMobile(),
                        contact.isPrimary()))
                .toList();
        List<CustomerHistoryEntry> entries = history.findByCustomerIdOrderByChangedAtDesc(customer.getId()).stream()
                .map(entry -> new CustomerHistoryEntry(entry.getFromStatus() == null ? null : entry.getFromStatus().name(),
                        entry.getToStatus().name(),
                        workflow.statusName(KycService.WORKFLOW, entry.getToStatus().name()), entry.getReason(),
                        entry.getChangedAt()))
                .toList();
        return new CustomerDetail(summary(customer), customer.getPrimaryIndustry(), customer.getDuplicateReason(),
                kyc(customer), taxCheck, contactViews, entries,
                workflow.availableActions(KycService.WORKFLOW, KycService.ref(customer), customer.getStatus().name()),
                accounts.account(customer));
    }

    private static DocumentView document(KycDocument document) {
        return new DocumentView(document.getId(), document.getFileId(), document.getFileName(),
                document.getContentType(), document.getSizeBytes(), document.getStatus(), document.getReason(),
                document.getUploadedAt(), document.getReviewedAt());
    }

    // ---- Views --------------------------------------------------------------------------------------------

    enum AddressKind {
        REGISTERED, OFFICE, FACTORY
    }

    @Schema(requiredProperties = {"customerId", "leadNumber", "companyName", "status", "statusName", "editable",
            "addresses", "checklist", "missing"})
    record KycView(UUID customerId, String leadNumber, String customerNumber, String companyName, String status, String statusName,
            boolean editable, String legalName, String gstin, String pan, String cin, List<AddressView> addresses,
            String bankAccountName, String bankAccountNumber, String bankIfsc, String bankName,
            List<ChecklistItem> checklist, List<String> missing, String rejectionReason, Instant submittedAt,
            Instant verifiedAt) {
    }

    @Schema(requiredProperties = {"kind", "addressLine", "city", "state", "pincode"})
    record AddressView(AddressKind kind, String addressLine, String city, String state, String pincode) {
    }

    @Schema(requiredProperties = {"code", "name", "mandatory", "canUpload"})
    record ChecklistItem(String code, String name, String description, boolean mandatory, DocumentView document,
            boolean canUpload) {
    }

    @Schema(requiredProperties = {"id", "fileId", "fileName", "contentType", "sizeBytes", "status", "uploadedAt"})
    record DocumentView(UUID id, UUID fileId, String fileName, String contentType, long sizeBytes, String status,
            String reason, Instant uploadedAt, Instant reviewedAt) {
    }

    @Schema(requiredProperties = {"id", "leadNumber", "companyName", "status", "statusName", "source", "location",
            "possibleDuplicate", "createdAt"})
    record CustomerSummary(UUID id, String leadNumber, String companyName, String status, String statusName,
            String source, String location, boolean possibleDuplicate, Instant createdAt, Instant kycSubmittedAt) {
    }

    @Schema(requiredProperties = {"customer", "primaryIndustry", "kyc", "taxCheck", "contacts", "history",
            "actions", "account"})
    record CustomerDetail(CustomerSummary customer, String primaryIndustry, String duplicateReason, KycView kyc,
            TaxCheck taxCheck, List<CustomerContactView> contacts, List<CustomerHistoryEntry> history, List<String> actions,
            AccountViews.AccountView account) {
    }

    record TaxCheck(String gstinStatus, String gstinLegalName, String panStatus, String panLegalName,
            Integer nameMatchScore, Instant checkedAt) {
    }

    @Schema(requiredProperties = {"name", "email", "mobile", "primary"})
    record CustomerContactView(String name, String email, String mobile, boolean primary) {
    }

    @Schema(requiredProperties = {"toStatus", "toStatusName", "changedAt"})
    record CustomerHistoryEntry(String fromStatus, String toStatus, String toStatusName, String reason, Instant changedAt) {
    }

    // ---- Input ----------------------------------------------------------------------------------------------

    /** Partial saves are allowed; completeness is checked on submit. */
    record KycProfileInput(@Size(max = 200) String legalName, @Size(max = 20) String gstin,
            @Size(max = 12) String pan, @Size(max = 30) String cin,
            @Valid @Size(max = 10) List<AddressInput> addresses, @Size(max = 200) String bankAccountName,
            @Pattern(regexp = "[0-9 ]{0,20}", message = "Digits only") String bankAccountNumber,
            @Size(max = 15) String bankIfsc, @Size(max = 120) String bankName) {

        @Override
        public String toString() {
            return "KycProfileInput[legalName=" + legalName + "]";
        }
    }

    record AddressInput(@NotNull AddressKind kind, @NotBlank @Size(max = 500) String addressLine,
            @NotBlank @Size(max = 100) String city, @NotBlank @Size(max = 100) String state,
            @NotBlank @Pattern(regexp = "[1-9][0-9]{5}", message = "Six-digit PIN code") String pincode) {
    }
}

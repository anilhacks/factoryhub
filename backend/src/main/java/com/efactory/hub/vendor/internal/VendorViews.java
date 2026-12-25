package com.efactory.hub.vendor.internal;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.workflow.WorkflowEngine;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What the vendor application and desk screening screens show. */
@Component
class VendorViews {

    private final DocumentRequirementRepository requirements;
    private final VendorContactRepository contacts;
    private final VendorStatusHistoryRepository history;
    private final MachineRepository machines;
    private final SkillTagRepository skills;
    private final TierRepository tiers;
    private final VendorRules rules;
    private final WorkflowEngine workflow;

    VendorViews(DocumentRequirementRepository requirements, VendorContactRepository contacts,
            VendorStatusHistoryRepository history, MachineRepository machines, SkillTagRepository skills,
            TierRepository tiers, VendorRules rules, WorkflowEngine workflow) {
        this.requirements = requirements;
        this.contacts = contacts;
        this.history = history;
        this.machines = machines;
        this.skills = skills;
        this.tiers = tiers;
        this.rules = rules;
        this.workflow = workflow;
    }

    ApplicationView application(Vendor vendor) {
        boolean editable = vendor.isApplicationOpen() && Caller.hasPermission(Permissions.COMPANY_EDIT)
                && vendor.getId().equals(Caller.tenantOf(Audience.VENDOR));
        Map<String, VendorDocument> uploaded = rules.documentsByCode(vendor.getId());
        List<DocumentItem> documents = requirements.findAllByOrderBySortOrderAscNameAsc().stream()
                .filter(requirement -> requirement.isActive() || uploaded.containsKey(requirement.getCode()))
                .map(requirement -> {
                    VendorDocument document = uploaded.get(requirement.getCode());
                    return new DocumentItem(requirement.getCode(), requirement.getName(), requirement.getDescription(),
                            requirement.isMandatory(), document == null ? null
                            : new UploadedDocument(document.getId(), document.getFileId(), document.getFileName(),
                                    document.getContentType(), document.getSizeBytes(), document.getUploadedAt()),
                            editable && requirement.isActive());
                })
                .toList();
        List<VendorContactView> contactViews = contacts.findByVendorIdOrderByPrimaryDescNameAsc(vendor.getId()).stream()
                .map(contact -> new VendorContactView(contact.getName(), contact.getDesignation(), contact.getEmail(),
                        contact.getMobile(), contact.isPrimary()))
                .toList();
        List<MachineView> machineViews = machines.findByVendorIdOrderByCreatedAt(vendor.getId()).stream()
                .map(VendorViews::machine).toList();
        return new ApplicationView(vendor.getId(), vendor.getVendorNumber(), vendor.getCompanyName(), vendor.getGstin(),
                vendor.getStatus().name(), workflow.statusName(VendorApplicationService.WORKFLOW,
                vendor.getStatus().name()), editable, vendor.getApplicationSubmittedAt(), vendor.getLegalName(),
                vendor.getPan(), vendor.getUdyamNumber(), vendor.getFactoryAddress(), vendor.getFactoryCity(),
                vendor.getFactoryState(), vendor.getFactoryPincode(), vendor.getBankAccountName(),
                vendor.getBankAccountNumber(), vendor.getBankIfsc(), vendor.getBankName(), contactViews,
                machineViews, documents, vendor.isApplicationOpen() ? rules.missing(vendor) : List.of(),
                vendor.getReturnReason(), vendor.getRejectionReason());
    }

    VendorSummary summary(Vendor vendor) {
        String tierName = vendor.getTierId() == null ? null
                : tiers.findById(vendor.getTierId()).map(Tier::getName).orElse(null);
        return new VendorSummary(vendor.getId(), vendor.getCompanyName(), vendor.getGstin(),
                vendor.getStatus().name(), workflow.statusName(VendorApplicationService.WORKFLOW,
                vendor.getStatus().name()), vendor.getSource().name(), vendor.getFactoryLocation(),
                vendor.isDuplicateFlag(), vendor.getApplicationSubmittedAt(), tierName, vendor.getCreatedAt());
    }

    VendorDetail detail(Vendor vendor) {
        Set<UUID> chosen = Set.copyOf(rules.skillIds(vendor.getId()));
        List<SkillChoice> skillChoices = skills.findAllByOrderBySortOrderAscNameAsc().stream()
                .filter(skill -> skill.isActive() || chosen.contains(skill.getId()))
                .map(skill -> new SkillChoice(skill.getId(), skill.getCode(), skill.getName(),
                        chosen.contains(skill.getId())))
                .toList();
        List<TierChoice> tierChoices = tiers.findAllByOrderBySortOrderAscNameAsc().stream()
                .filter(tier -> tier.isActive() || tier.getId().equals(vendor.getTierId()))
                .map(tier -> new TierChoice(tier.getId(), tier.getCode(), tier.getName(), tier.getDescription()))
                .toList();
        Screening screening = new Screening(vendor.isAwaitingScreening(), vendor.getGstinCheckStatus(),
                vendor.getGstinLegalName(), vendor.getPanCheckStatus(), vendor.getPanLegalName(),
                vendor.getNameMatchScore(), vendor.getTaxIdsCheckedAt(), skillChoices, tierChoices,
                vendor.getTierId(), vendor.getScreeningNote(),
                vendor.isAwaitingScreening() ? rules.screeningOpen(vendor) : List.of(), vendor.getScreenedAt());
        List<VendorHistoryEntry> entries = history.findByVendorIdOrderByChangedAtDesc(vendor.getId()).stream()
                .map(entry -> new VendorHistoryEntry(entry.getFromStatus() == null ? null : entry.getFromStatus().name(),
                        entry.getToStatus().name(), workflow.statusName(VendorApplicationService.WORKFLOW,
                        entry.getToStatus().name()), entry.getReason(), entry.getChangedAt()))
                .toList();
        return new VendorDetail(summary(vendor), vendor.getDuplicateReason(), application(vendor), screening, entries,
                workflow.availableActions(VendorApplicationService.WORKFLOW, VendorApplicationService.ref(vendor),
                        vendor.getStatus().name()));
    }

    static MachineView machine(Machine machine) {
        return new MachineView(machine.getId(), machine.getMachineType(), machine.getMake(), machine.getModel(),
                machine.getQuantity(), machine.getBedSize(), machine.getPrecisionNote(), machine.getClaimStatus(),
                machine.getClaimNote());
    }

    // ---- Views --------------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"vendorId", "companyName", "gstin", "status", "statusName", "editable",
            "contacts", "machines", "documents", "missing"})
    record ApplicationView(UUID vendorId, String vendorNumber, String companyName, String gstin, String status, String statusName,
            boolean editable, Instant submittedAt, String legalName, String pan, String udyamNumber,
            String factoryAddress, String factoryCity, String factoryState, String factoryPincode,
            String bankAccountName, String bankAccountNumber, String bankIfsc, String bankName,
            List<VendorContactView> contacts, List<MachineView> machines, List<DocumentItem> documents,
            List<String> missing, String returnReason, String rejectionReason) {
    }

    @Schema(requiredProperties = {"name", "email", "mobile", "primary"})
    record VendorContactView(String name, String designation, String email, String mobile, boolean primary) {
    }

    @Schema(requiredProperties = {"id", "machineType", "make", "quantity", "claimStatus"})
    record MachineView(UUID id, String machineType, String make, String model, int quantity, String bedSize,
            String precision, String claimStatus, String claimNote) {
    }

    @Schema(requiredProperties = {"code", "name", "mandatory", "canUpload"})
    record DocumentItem(String code, String name, String description, boolean mandatory, UploadedDocument document,
            boolean canUpload) {
    }

    @Schema(requiredProperties = {"id", "fileId", "fileName", "contentType", "sizeBytes", "uploadedAt"})
    record UploadedDocument(UUID id, UUID fileId, String fileName, String contentType, long sizeBytes,
            Instant uploadedAt) {
    }

    @Schema(requiredProperties = {"id", "companyName", "gstin", "status", "statusName", "source", "factoryLocation",
            "possibleDuplicate", "createdAt"})
    record VendorSummary(UUID id, String companyName, String gstin, String status, String statusName, String source,
            String factoryLocation, boolean possibleDuplicate, Instant submittedAt, String tierName,
            Instant createdAt) {
    }

    @Schema(requiredProperties = {"vendor", "application", "screening", "history", "actions"})
    record VendorDetail(VendorSummary vendor, String duplicateReason, ApplicationView application,
            Screening screening, List<VendorHistoryEntry> history, List<String> actions) {
    }

    @Schema(requiredProperties = {"awaitingScreening", "skills", "tiers", "open"})
    record Screening(boolean awaitingScreening, String gstinStatus, String gstinLegalName, String panStatus,
            String panLegalName, Integer nameMatchScore, Instant taxIdsCheckedAt, List<SkillChoice> skills,
            List<TierChoice> tiers, UUID tierId, String note, List<String> open, Instant screenedAt) {
    }

    @Schema(requiredProperties = {"id", "code", "name", "selected"})
    record SkillChoice(UUID id, String code, String name, boolean selected) {
    }

    @Schema(requiredProperties = {"id", "code", "name"})
    record TierChoice(UUID id, String code, String name, String description) {
    }

    @Schema(requiredProperties = {"toStatus", "toStatusName", "changedAt"})
    record VendorHistoryEntry(String fromStatus, String toStatus, String toStatusName, String reason, Instant changedAt) {
    }

    // ---- Input ----------------------------------------------------------------------------------------------

    /** Partial saves are allowed; completeness is checked on submit. */
    record ApplicationInput(@Size(max = 200) String legalName, @Size(max = 12) String pan,
            @Size(max = 25) String udyamNumber, @Size(max = 500) String factoryAddress,
            @Size(max = 100) String factoryCity, @Size(max = 100) String factoryState,
            @Size(max = 6) String factoryPincode, @Size(max = 200) String bankAccountName,
            @Pattern(regexp = "[0-9 ]{0,20}", message = "Digits only") String bankAccountNumber,
            @Size(max = 15) String bankIfsc, @Size(max = 120) String bankName) {

        @Override
        public String toString() {
            return "ApplicationInput[legalName=" + legalName + "]";
        }
    }

    record ContactInput(@NotBlank @Size(max = 120) String name, @Size(max = 120) String designation,
            @NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 20) String mobile) {
    }

    record MachineInput(@NotBlank @Size(max = 100) String machineType, @NotBlank @Size(max = 100) String make,
            @Size(max = 100) String model, @Min(1) @Max(999) int quantity, @Size(max = 100) String bedSize,
            @Size(max = 100) String precision) {
    }

    record ContactsInput(@Valid @Size(max = 10) List<ContactInput> contacts) {
    }

    record MachinesInput(@Valid @Size(min = 1, max = 200) List<MachineInput> machines) {
    }
}

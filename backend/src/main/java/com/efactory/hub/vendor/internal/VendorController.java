package com.efactory.hub.vendor.internal;

import com.efactory.hub.shared.web.ApiPaths;
import com.efactory.hub.vendor.internal.VendorMastersService.DocumentRequirementView;
import com.efactory.hub.vendor.internal.VendorMastersService.MasterView;
import com.efactory.hub.vendor.internal.VendorViews.ApplicationInput;
import com.efactory.hub.vendor.internal.VendorViews.ApplicationView;
import com.efactory.hub.vendor.internal.VendorViews.ContactsInput;
import com.efactory.hub.vendor.internal.VendorViews.MachineInput;
import com.efactory.hub.vendor.internal.VendorViews.MachinesInput;
import com.efactory.hub.vendor.internal.VendorViews.VendorDetail;
import com.efactory.hub.vendor.internal.VendorViews.VendorSummary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Vendor application (ST-09.6, ST-09.2, ST-09.3) and desk screening (ST-09.4, ST-09.5). */
@Tag(name = "Vendors")
@RestController
class VendorController {

    private static final String ME = ApiPaths.V1 + "/vendors/me/application";
    private static final String STAFF = ApiPaths.V1 + "/vendors/{id}";

    private final VendorApplicationService applications;
    private final VendorMastersService masters;

    VendorController(VendorApplicationService applications, VendorMastersService masters) {
        this.applications = applications;
        this.masters = masters;
    }

    // ---- Vendor ------------------------------------------------------------------------------------

    @Operation(operationId = "getMyApplication", summary = "My company's application, with what is missing")
    @GetMapping(ME)
    ApplicationView myApplication() {
        return applications.myApplication();
    }

    @Operation(operationId = "saveMyApplication", summary = "Save company, factory and bank details")
    @PutMapping(ME)
    ApplicationView save(@Valid @RequestBody ApplicationInput input) {
        return applications.saveApplication(input);
    }

    @Operation(operationId = "replaceMyContacts", summary = "Replace the further contacts")
    @PutMapping(ME + "/contacts")
    ApplicationView contacts(@Valid @RequestBody ContactsInput input) {
        return applications.replaceContacts(input.contacts());
    }

    @Operation(operationId = "attachMyVendorDocument", summary = "Attach an uploaded file to a required document")
    @PutMapping(ME + "/documents/{code}")
    ApplicationView attach(@PathVariable String code, @Valid @RequestBody AttachRequest request) {
        return applications.attachDocument(code, request.fileId());
    }

    @Operation(operationId = "addMyMachines", summary = "Add one or more machines")
    @PostMapping(ME + "/machines")
    ApplicationView addMachines(@Valid @RequestBody MachinesInput input) {
        return applications.addMachines(input.machines());
    }

    @Operation(operationId = "updateMyMachine", summary = "Change a machine")
    @PutMapping(ME + "/machines/{machineId}")
    ApplicationView updateMachine(@PathVariable UUID machineId, @Valid @RequestBody MachineInput input) {
        return applications.updateMachine(machineId, input);
    }

    @Operation(operationId = "removeMyMachine", summary = "Remove a machine")
    @DeleteMapping(ME + "/machines/{machineId}")
    ApplicationView removeMachine(@PathVariable UUID machineId) {
        return applications.removeMachine(machineId);
    }

    @Operation(operationId = "submitMyApplication",
            summary = "Submit; if anything is missing the status becomes Documents Incomplete with the list")
    @PostMapping(ME + "/submit")
    ApplicationView submit() {
        return applications.submit();
    }

    // ---- Back office -----------------------------------------------------------------------------

    @Operation(operationId = "listVendors", summary = "Vendors, newest first, optionally by status and free text")
    @GetMapping(ApiPaths.V1 + "/vendors")
    List<VendorSummary> list(@RequestParam(required = false) VendorStatus status,
            @Parameter(description = "Free text: company or legal name, vendor ID, GSTIN, PAN, Udyam number, "
                    + "factory location, contact name, email or mobile")
            @RequestParam(required = false) String q) {
        return applications.list(status, q);
    }

    @Operation(operationId = "getVendor", summary = "A vendor with application, screening and history")
    @GetMapping(STAFF)
    VendorDetail detail(@PathVariable UUID id) {
        return applications.detail(id);
    }

    @Operation(operationId = "checkVendorTaxIds", summary = "Check GSTIN and PAN")
    @PostMapping(STAFF + "/screening/tax-id-check")
    VendorDetail checkTaxIds(@PathVariable UUID id) {
        return applications.checkTaxIds(id);
    }

    @Operation(operationId = "reviewMachineClaim", summary = "Accept or query a machine claim")
    @PostMapping(STAFF + "/machines/{machineId}/claim")
    VendorDetail reviewMachine(@PathVariable UUID id, @PathVariable UUID machineId,
            @Valid @RequestBody ClaimDecision request) {
        return applications.reviewMachine(id, machineId, request.accept(), request.note());
    }

    @Operation(operationId = "saveScreening", summary = "Core skills, preliminary tier and note")
    @PutMapping(STAFF + "/screening")
    VendorDetail saveScreening(@PathVariable UUID id, @Valid @RequestBody ScreeningInput input) {
        return applications.saveScreening(id, input.skillIds(), input.tierId(), input.note());
    }

    @Operation(operationId = "completeScreening", summary = "Complete desk screening")
    @PostMapping(STAFF + "/screening/complete")
    VendorDetail complete(@PathVariable UUID id) {
        return applications.completeScreening(id);
    }

    @Operation(operationId = "returnApplication", summary = "Return the application to the vendor with a reason")
    @PostMapping(STAFF + "/return")
    VendorDetail returnToVendor(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request) {
        return applications.returnToVendor(id, request.reason());
    }

    @Operation(operationId = "rejectApplication", summary = "Reject the application with a reason")
    @PostMapping(STAFF + "/reject")
    VendorDetail reject(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request) {
        return applications.reject(id, request.reason());
    }

    // ---- Settings (D-26) ----------------------------------------------------------------------------

    @Operation(operationId = "listVendorDocumentRequirements", summary = "Documents the vendor application asks for")
    @GetMapping(ApiPaths.V1 + "/settings/vendor-document-requirements")
    List<DocumentRequirementView> documentRequirements() {
        return masters.documentRequirements();
    }

    @Operation(operationId = "createVendorDocumentRequirement", summary = "Add a required document")
    @PostMapping(ApiPaths.V1 + "/settings/vendor-document-requirements")
    @ResponseStatus(HttpStatus.CREATED)
    DocumentRequirementView createDocumentRequirement(@Valid @RequestBody RequirementInput input) {
        return masters.createDocumentRequirement(input.name(), input.description(), input.mandatory(),
                input.sortOrder());
    }

    @Operation(operationId = "updateVendorDocumentRequirement", summary = "Change or retire a required document")
    @PutMapping(ApiPaths.V1 + "/settings/vendor-document-requirements/{entryId}")
    DocumentRequirementView updateDocumentRequirement(@PathVariable UUID entryId,
            @Valid @RequestBody RequirementInput input) {
        return masters.updateDocumentRequirement(entryId, input.name(), input.description(), input.mandatory(),
                input.active(), input.sortOrder());
    }

    @Operation(operationId = "listSkillTags", summary = "Core skill tags")
    @GetMapping(ApiPaths.V1 + "/settings/skill-tags")
    List<MasterView> skillTags() {
        return masters.skillTags();
    }

    @Operation(operationId = "createSkillTag", summary = "Add a skill tag")
    @PostMapping(ApiPaths.V1 + "/settings/skill-tags")
    @ResponseStatus(HttpStatus.CREATED)
    MasterView createSkillTag(@Valid @RequestBody MasterInput input) {
        return masters.createSkillTag(input.name(), input.sortOrder());
    }

    @Operation(operationId = "updateSkillTag", summary = "Rename or retire a skill tag")
    @PutMapping(ApiPaths.V1 + "/settings/skill-tags/{entryId}")
    MasterView updateSkillTag(@PathVariable UUID entryId, @Valid @RequestBody MasterInput input) {
        return masters.updateSkillTag(entryId, input.name(), input.active(), input.sortOrder());
    }

    @Operation(operationId = "listTiers", summary = "Machining tiers")
    @GetMapping(ApiPaths.V1 + "/settings/tiers")
    List<MasterView> tiers() {
        return masters.tiers();
    }

    @Operation(operationId = "createTier", summary = "Add a machining tier")
    @PostMapping(ApiPaths.V1 + "/settings/tiers")
    @ResponseStatus(HttpStatus.CREATED)
    MasterView createTier(@Valid @RequestBody MasterInput input) {
        return masters.createTier(input.name(), input.description(), input.sortOrder());
    }

    @Operation(operationId = "updateTier", summary = "Change or retire a machining tier")
    @PutMapping(ApiPaths.V1 + "/settings/tiers/{entryId}")
    MasterView updateTier(@PathVariable UUID entryId, @Valid @RequestBody MasterInput input) {
        return masters.updateTier(entryId, input.name(), input.description(), input.active(), input.sortOrder());
    }

    record AttachRequest(@NotNull UUID fileId) {
    }

    record ClaimDecision(boolean accept, @Size(max = 1000) String note) {
    }

    record ScreeningInput(@Size(max = 30) List<@NotNull UUID> skillIds, UUID tierId, @Size(max = 2000) String note) {
    }

    record ReasonRequest(@NotBlank @Size(max = 2000) String reason) {
    }

    record RequirementInput(@NotBlank @Size(max = 120) String name, @Size(max = 500) String description,
            boolean mandatory, boolean active, int sortOrder) {
    }

    record MasterInput(@NotBlank @Size(max = 120) String name, @Size(max = 500) String description, boolean active,
            int sortOrder) {
    }
}

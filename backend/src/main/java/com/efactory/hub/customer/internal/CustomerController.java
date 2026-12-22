package com.efactory.hub.customer.internal;

import com.efactory.hub.customer.internal.KycChecklistService.RequirementView;
import com.efactory.hub.customer.internal.KycViews.CustomerDetail;
import com.efactory.hub.customer.internal.KycViews.CustomerSummary;
import com.efactory.hub.customer.internal.KycViews.KycProfileInput;
import com.efactory.hub.customer.internal.KycViews.KycView;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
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

/** Customer KYC (ST-06.3 to ST-06.5): the customer's own pages and the back office review. */
@Tag(name = "Customers")
@RestController
class CustomerController {

    private static final String ME = ApiPaths.V1 + "/customers/me/kyc";

    private final KycService kyc;
    private final KycChecklistService checklist;

    CustomerController(KycService kyc, KycChecklistService checklist) {
        this.kyc = kyc;
        this.checklist = checklist;
    }

    // ---- Customer --------------------------------------------------------------------------------

    @Operation(operationId = "getMyKyc", summary = "My company's KYC: details, checklist and status")
    @GetMapping(ME)
    KycView myKyc() {
        return kyc.myKyc();
    }

    @Operation(operationId = "saveMyKycProfile", summary = "Save company, tax, address and bank details")
    @PutMapping(ME + "/profile")
    KycView saveProfile(@Valid @RequestBody KycProfileInput input) {
        return kyc.saveProfile(input);
    }

    @Operation(operationId = "attachMyKycDocument", summary = "Attach an uploaded file to a checklist item")
    @PutMapping(ME + "/documents/{code}")
    KycView attach(@PathVariable String code, @Valid @RequestBody AttachRequest request) {
        return kyc.attachDocument(code, request.fileId());
    }

    @Operation(operationId = "submitMyKyc", summary = "Submit the KYC for review")
    @PostMapping(ME + "/submit")
    KycView submit() {
        return kyc.submit();
    }

    // ---- Back office -----------------------------------------------------------------------------

    @Operation(operationId = "listCustomers", summary = "Customers, newest first, optionally by status and free text")
    @GetMapping(ApiPaths.V1 + "/customers")
    List<CustomerSummary> list(@RequestParam(required = false) CustomerStatus status,
            @Parameter(description = "Free text: company or legal name, Lead Number, Customer ID, GSTIN, PAN, CIN, "
                    + "location, industry, contact name, email or mobile")
            @RequestParam(required = false) String q) {
        return kyc.list(status, q);
    }

    @Operation(operationId = "getCustomer", summary = "A customer with KYC, checks, contacts and history")
    @GetMapping(ApiPaths.V1 + "/customers/{id}")
    CustomerDetail detail(@PathVariable UUID id) {
        return kyc.detail(id);
    }

    @Operation(operationId = "recheckCustomerTaxIds", summary = "Check GSTIN and PAN again")
    @PostMapping(ApiPaths.V1 + "/customers/{id}/kyc/tax-id-check")
    CustomerDetail recheck(@PathVariable UUID id) {
        return kyc.recheckTaxIds(id);
    }

    @Operation(operationId = "decideKycDocument", summary = "Approve or reject one KYC document")
    @PostMapping(ApiPaths.V1 + "/customers/{id}/kyc/documents/{documentId}/decision")
    CustomerDetail decide(@PathVariable UUID id, @PathVariable UUID documentId,
            @Valid @RequestBody DocumentDecision request) {
        return kyc.decideDocument(id, documentId, request.approve(), request.reason());
    }

    @Operation(operationId = "completeKycReview", summary = "Verify the KYC, or return it for correction")
    @PostMapping(ApiPaths.V1 + "/customers/{id}/kyc/decision")
    CustomerDetail complete(@PathVariable UUID id, @Valid @RequestBody ReviewDecision request) {
        return kyc.completeReview(id, request.decision() == ReviewOutcome.VERIFY, request.note());
    }

    // ---- Checklist settings (D-24) -----------------------------------------------------------------

    @Operation(operationId = "listKycRequirements", summary = "The KYC checklist")
    @GetMapping(ApiPaths.V1 + "/settings/kyc-requirements")
    List<RequirementView> requirements() {
        return checklist.list();
    }

    @Operation(operationId = "createKycRequirement", summary = "Add a checklist item")
    @PostMapping(ApiPaths.V1 + "/settings/kyc-requirements")
    @ResponseStatus(HttpStatus.CREATED)
    RequirementView create(@Valid @RequestBody RequirementInput input) {
        return checklist.create(input.name(), input.description(), input.mandatory(), input.sortOrder());
    }

    @Operation(operationId = "updateKycRequirement", summary = "Rename, make optional or retire a checklist item")
    @PutMapping(ApiPaths.V1 + "/settings/kyc-requirements/{id}")
    RequirementView update(@PathVariable UUID id, @Valid @RequestBody RequirementInput input) {
        return checklist.update(id, input.name(), input.description(), input.mandatory(), input.active(),
                input.sortOrder());
    }

    record AttachRequest(@NotNull UUID fileId) {
    }

    record DocumentDecision(boolean approve, @Size(max = 1000) String reason) {
    }

    enum ReviewOutcome {
        VERIFY, RETURN
    }

    record ReviewDecision(@NotNull ReviewOutcome decision, @Size(max = 2000) String note) {
    }

    record RequirementInput(@NotBlank @Size(max = 120) String name, @Size(max = 500) String description,
            boolean mandatory, boolean active, int sortOrder) {
    }
}

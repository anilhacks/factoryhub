package com.efactory.hub.customer.internal;

import com.efactory.hub.customer.internal.CustomerAccountService.AssignmentCandidates;
import com.efactory.hub.customer.internal.CustomerAccountService.AssignmentInput;
import com.efactory.hub.customer.internal.CustomerAccountService.NeedsProfileInput;
import com.efactory.hub.customer.internal.CustomerAccountService.PaymentTermsInput;
import com.efactory.hub.customer.internal.AccountViews.AccountView;
import com.efactory.hub.customer.internal.AgreementService.AgreementDecisionInput;
import com.efactory.hub.customer.internal.AgreementService.SignedCopyInput;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Customer profiling, agreements and activation (EP-07, EP-08). */
@Tag(name = "Customer account")
@RestController
class CustomerAccountController {

    private static final String ME = ApiPaths.V1 + "/customers/me";
    private static final String CUSTOMER = ApiPaths.V1 + "/customers/{id}";

    private final CustomerAccountService accounts;
    private final AgreementService agreements;

    CustomerAccountController(CustomerAccountService accounts, AgreementService agreements) {
        this.accounts = accounts;
        this.agreements = agreements;
    }

    // ---- Customer --------------------------------------------------------------------------------

    @Operation(operationId = "getMyAccount", summary = "My account: onboarding steps, contacts, terms, agreements, RFQ access")
    @GetMapping(ME + "/account")
    AccountView myAccount() {
        return accounts.myAccount();
    }

    @Operation(operationId = "chooseMyPaymentTerms", summary = "Choose advance or milestone payment terms")
    @PutMapping(ME + "/payment-terms")
    AccountView choosePaymentTerms(@Valid @RequestBody PaymentTermsInput input) {
        return accounts.choosePaymentTerms(input.terms());
    }

    @Operation(operationId = "uploadMySignedAgreement", summary = "Attach the signed copy of an agreement")
    @PutMapping(ME + "/agreements/{agreementId}/signed-copy")
    AccountView uploadSignedCopy(@PathVariable UUID agreementId, @Valid @RequestBody SignedCopyInput input) {
        return agreements.uploadSignedCopy(agreementId, input.fileId());
    }

    // ---- Back office -----------------------------------------------------------------------------

    @Operation(operationId = "getCustomerAccount", summary = "A customer's account setup")
    @GetMapping(CUSTOMER + "/account")
    AccountView account(@PathVariable UUID id) {
        return accounts.account(id);
    }

    @Operation(operationId = "saveCustomerNeedsProfile", summary = "Save the customer's needs profile")
    @PutMapping(CUSTOMER + "/needs-profile")
    AccountView saveNeedsProfile(@PathVariable UUID id, @Valid @RequestBody NeedsProfileInput input) {
        return accounts.saveNeedsProfile(id, input);
    }

    @Operation(operationId = "listAssignmentCandidates", summary = "Relationship managers and engineers with their load")
    @GetMapping(ApiPaths.V1 + "/customers/assignment-candidates")
    AssignmentCandidates candidates() {
        return accounts.candidates();
    }

    @Operation(operationId = "assignCustomer", summary = "Assign the relationship manager and/or engineer")
    @PutMapping(CUSTOMER + "/assignment")
    AccountView assign(@PathVariable UUID id, @Valid @RequestBody AssignmentInput input) {
        return accounts.assign(id, input);
    }

    @Operation(operationId = "autoAssignCustomer", summary = "Assign whoever has the fewest customers to each open role")
    @PostMapping(CUSTOMER + "/assignment/auto")
    AccountView autoAssign(@PathVariable UUID id) {
        return accounts.autoAssign(id);
    }

    @Operation(operationId = "sendCustomerAgreements", summary = "Generate the NDA and MSA and send them for signature")
    @PostMapping(CUSTOMER + "/agreements/send")
    AccountView sendAgreements(@PathVariable UUID id) {
        return agreements.send(id);
    }

    @Operation(operationId = "decideCustomerAgreement", summary = "Verify a signed agreement with validity dates, or reject it")
    @PostMapping(CUSTOMER + "/agreements/{agreementId}/decision")
    AccountView decide(@PathVariable UUID id, @PathVariable UUID agreementId,
            @Valid @RequestBody AgreementDecisionInput input) {
        return agreements.decide(id, agreementId, input);
    }

    @Operation(operationId = "renewCustomerAgreement", summary = "Start the renewal of an NDA or MSA")
    @PostMapping(CUSTOMER + "/agreements/{kind}/renew")
    AccountView renew(@PathVariable UUID id, @PathVariable Agreement.Kind kind) {
        return agreements.renew(id, kind);
    }

    @Operation(operationId = "activateCustomer", summary = "Activate the account and issue the Customer ID")
    @PostMapping(CUSTOMER + "/activate")
    AccountView activate(@PathVariable UUID id) {
        return accounts.activate(id);
    }
}

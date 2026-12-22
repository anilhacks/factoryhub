package com.efactory.hub.vendor.internal;

import com.efactory.hub.shared.web.ApiPaths;
import com.efactory.hub.vendor.internal.VendorValidationService.RateCardInput;
import com.efactory.hub.vendor.internal.VendorValidationService.SignedCopyRequest;
import com.efactory.hub.vendor.internal.VendorValidationService.VendorAgreementDecisionInput;
import com.efactory.hub.vendor.internal.VendorValidationViews.CommercialsView;
import com.efactory.hub.vendor.internal.VendorValidationViews.MyOnboardingView;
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

/** Vendor commercials, agreements and activation (EP-12). */
@Tag(name = "Vendor commercials")
@RestController
class VendorValidationController {

    private static final String VENDOR = ApiPaths.V1 + "/vendors/{id}";

    private final VendorValidationService service;

    VendorValidationController(VendorValidationService service) {
        this.service = service;
    }

    // ---- Vendor ----------------------------------------------------------------------------------

    @Operation(operationId = "getMyVendorOnboarding", summary = "My onboarding progress and agreements")
    @GetMapping(ApiPaths.V1 + "/vendors/me/onboarding")
    MyOnboardingView mine() {
        return service.mine();
    }

    @Operation(operationId = "uploadMyVendorSignedAgreement", summary = "Attach the signed copy of an agreement")
    @PutMapping(ApiPaths.V1 + "/vendors/me/agreements/{agreementId}/signed-copy")
    MyOnboardingView uploadSignedCopy(@PathVariable UUID agreementId, @Valid @RequestBody SignedCopyRequest input) {
        return service.uploadSignedCopy(agreementId, input.fileId());
    }

    // ---- Back office -----------------------------------------------------------------------------

    @Operation(operationId = "getVendorCommercials", summary = "Rate card and benchmark, agreements and activation")
    @GetMapping(VENDOR + "/commercials")
    CommercialsView commercials(@PathVariable UUID id) {
        return service.commercials(id);
    }

    @Operation(operationId = "saveVendorRateCard", summary = "Save hourly rates, material handling, capacity and payment terms")
    @PutMapping(VENDOR + "/rate-card")
    CommercialsView saveRateCard(@PathVariable UUID id, @Valid @RequestBody RateCardInput input) {
        return service.saveRateCard(id, input);
    }

    @Operation(operationId = "agreeVendorCommercials", summary = "Record that commercials are agreed")
    @PostMapping(VENDOR + "/commercials/agree")
    CommercialsView agree(@PathVariable UUID id) {
        return service.agreeCommercials(id);
    }

    @Operation(operationId = "sendVendorAgreements", summary = "Generate the NDA, SLA, QAP and confidentiality policy and send them")
    @PostMapping(VENDOR + "/agreements/send")
    CommercialsView send(@PathVariable UUID id) {
        return service.sendAgreements(id);
    }

    @Operation(operationId = "decideVendorAgreement", summary = "Verify a signed agreement with validity dates, or reject it")
    @PostMapping(VENDOR + "/agreements/{agreementId}/decision")
    CommercialsView decide(@PathVariable UUID id, @PathVariable UUID agreementId,
            @Valid @RequestBody VendorAgreementDecisionInput input) {
        return service.decide(id, agreementId, input);
    }

    @Operation(operationId = "renewVendorAgreement", summary = "Start the renewal of an agreement")
    @PostMapping(VENDOR + "/agreements/{kind}/renew")
    CommercialsView renew(@PathVariable UUID id, @PathVariable VendorAgreement.Kind kind) {
        return service.renew(id, kind);
    }

    @Operation(operationId = "activateVendor", summary = "Issue the Vendor ID and open the portal for RFQs")
    @PostMapping(VENDOR + "/activate")
    CommercialsView activate(@PathVariable UUID id) {
        return service.activate(id);
    }
}

package com.efactory.hub.vendor.internal;

import com.efactory.hub.iam.OtpChannel;
import com.efactory.hub.iam.SignInStep;
import com.efactory.hub.shared.web.ApiPaths;
import com.efactory.hub.vendor.internal.VendorSignUpService.VendorSignUp;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Sign-in and registration")
@RestController
class VendorSignUpController {

    private final VendorSignUpService signUps;

    VendorSignUpController(VendorSignUpService signUps) {
        this.signUps = signUps;
    }

    @Operation(operationId = "signUpVendor", summary = "Register a vendor company from an emailed link",
            description = "Basic details only (D-17). Creates the vendor as Applied and the account owner's login, "
                    + "then sends a code by the chosen channel.")
    @PostMapping(ApiPaths.V1 + "/auth/signup/vendor")
    @ResponseStatus(HttpStatus.CREATED)
    VendorSignUpResponse signUp(@Valid @RequestBody VendorSignUpRequest request) {
        var result = signUps.signUp(new VendorSignUp(request.token(), request.companyName(), request.contactName(),
                request.mobile(), request.gstin(), request.factoryLocation(), request.password(),
                request.otpChannel()));
        return new VendorSignUpResponse(result.nextStep());
    }

    record VendorSignUpRequest(@NotBlank @Size(max = 200) String token,
            @NotBlank @Size(max = 200) String companyName, @NotBlank @Size(max = 120) String contactName,
            @NotBlank @Size(max = 20) String mobile, @NotBlank @Size(max = 15) String gstin,
            @NotBlank @Size(max = 200) String factoryLocation, @NotBlank @Size(max = 512) String password,
            OtpChannel otpChannel) {

        @Override
        public String toString() {
            return "VendorSignUpRequest[companyName=" + companyName + "]";
        }
    }

    @Schema(requiredProperties = {"nextStep"})
    record VendorSignUpResponse(SignInStep nextStep) {
    }
}

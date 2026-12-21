package com.efactory.hub.customer.internal;

import com.efactory.hub.customer.internal.CustomerSignUpService.CustomerSignUp;
import com.efactory.hub.iam.OtpChannel;
import com.efactory.hub.iam.SignInStep;
import com.efactory.hub.shared.web.ApiPaths;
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
class CustomerSignUpController {

    private final CustomerSignUpService signUps;

    CustomerSignUpController(CustomerSignUpService signUps) {
        this.signUps = signUps;
    }

    @Operation(operationId = "signUpCustomer", summary = "Register a customer company from an emailed link",
            description = "Creates the Lead and the account owner's login, then sends a code by the chosen channel.")
    @PostMapping(ApiPaths.V1 + "/auth/signup/customer")
    @ResponseStatus(HttpStatus.CREATED)
    CustomerSignUpResponse signUp(@Valid @RequestBody CustomerSignUpRequest request) {
        var result = signUps.signUp(new CustomerSignUp(request.token(), request.companyName(), request.contactName(),
                request.mobile(), request.location(), request.primaryIndustry(), request.password(),
                request.otpChannel()));
        return new CustomerSignUpResponse(result.leadNumber(), result.signUp().nextStep());
    }

    record CustomerSignUpRequest(@NotBlank @Size(max = 200) String token,
            @NotBlank @Size(max = 200) String companyName, @NotBlank @Size(max = 120) String contactName,
            @NotBlank @Size(max = 20) String mobile, @NotBlank @Size(max = 200) String location,
            @NotBlank @Size(max = 120) String primaryIndustry, @NotBlank @Size(max = 512) String password,
            OtpChannel otpChannel) {

        @Override
        public String toString() {
            return "CustomerSignUpRequest[companyName=" + companyName + "]";
        }
    }

    @Schema(requiredProperties = {"leadNumber", "nextStep"})
    record CustomerSignUpResponse(String leadNumber, SignInStep nextStep) {
    }
}

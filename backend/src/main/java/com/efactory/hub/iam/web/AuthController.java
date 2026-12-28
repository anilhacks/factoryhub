package com.efactory.hub.iam.web;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.OtpChannel;
import com.efactory.hub.iam.SignInStep;
import com.efactory.hub.iam.account.AccountService;
import com.efactory.hub.iam.internal.IamProperties;
import com.efactory.hub.iam.link.LinkService;
import com.efactory.hub.iam.link.LinkService.LinkDetails;
import com.efactory.hub.iam.signin.SignInService;
import com.efactory.hub.iam.signin.SignInService.TotpEnrolment;
import com.efactory.hub.iam.signin.SignInService.TotpResult;
import com.efactory.hub.iam.signin.TokenService;
import com.efactory.hub.iam.signin.TokenService.IssuedTokens;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Public sign-in and registration endpoints. Tokens from emailed links travel in request bodies, never
 * in URLs, so they do not end up in access logs. The refresh token is only ever set as an HttpOnly
 * cookie scoped to {@code /api/v1/auth}.
 */
@Tag(name = "Sign-in and registration")
@RestController
@RequestMapping(ApiPaths.V1 + "/auth")
class AuthController {

    private static final String COOKIE_PATH = ApiPaths.V1 + "/auth";

    private final LinkService links;
    private final SignInService signIn;
    private final TokenService tokens;
    private final AccountService accounts;
    private final IamProperties properties;

    AuthController(LinkService links, SignInService signIn, TokenService tokens, AccountService accounts,
            IamProperties properties) {
        this.links = links;
        this.signIn = signIn;
        this.tokens = tokens;
        this.accounts = accounts;
        this.properties = properties;
    }

    @Operation(operationId = "requestRegistrationLink", summary = "Email a registration link",
            description = "Always answers 202, whether or not the email already has an account.")
    @PostMapping("/registration-links")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void requestRegistrationLink(@Valid @RequestBody LinkRequest request, HttpServletRequest http) {
        links.requestSelfRegistration(request.email(), request.audience(), http.getRemoteAddr());
    }

    @Operation(operationId = "openLink", summary = "Check an emailed link and read what its page needs")
    @PostMapping("/links/open")
    LinkDetails openLink(@Valid @RequestBody TokenRequest request) {
        return links.open(request.token());
    }

    @Operation(operationId = "signUpStaff", summary = "Staff member sets a password from their set-up link")
    @PostMapping("/signup/staff")
    SignInStep signUpStaff(@Valid @RequestBody StaffSignUpRequest request) {
        return accounts.completeStaffSetUp(request.token(), request.password(), request.mobile());
    }

    @Operation(operationId = "signUpMember",
            summary = "User added by their company admin sets a password and chooses the code channel")
    @PostMapping("/signup/member")
    SignInStep signUpMember(@Valid @RequestBody MemberSignUpRequest request) {
        return accounts.completeMemberSignUp(request.token(), request.password(), request.mobile(),
                request.otpChannel());
    }

    @Operation(operationId = "login", summary = "Sign in with email and password; returns the second step")
    @PostMapping("/login")
    SignInStep login(@Valid @RequestBody LoginRequest request) {
        return signIn.login(request.email(), request.password());
    }

    @Operation(operationId = "sendOtp", summary = "Send a new code, on the same or the other channel")
    @PostMapping("/otp/send")
    SignInStep sendOtp(@Valid @RequestBody SendOtpRequest request) {
        return signIn.resendOtp(request.challengeId(), request.channel());
    }

    @Operation(operationId = "verifyOtp", summary = "Enter the code; starts the session")
    @PostMapping("/otp/verify")
    SessionResponse verifyOtp(@Valid @RequestBody CodeRequest request, HttpServletResponse response) {
        return session(signIn.verifyOtp(request.challengeId(), request.code()), List.of(), response);
    }

    @Operation(operationId = "continueSignIn",
            summary = "Start the session without a code, when the second factor is switched off (step NONE)")
    @PostMapping("/continue")
    SessionResponse continueSignIn(@Valid @RequestBody ChallengeRequest request, HttpServletResponse response) {
        return session(signIn.continueWithoutCode(request.challengeId()), List.of(), response);
    }

    @Operation(operationId = "startTotpEnrolment", summary = "Create an authenticator secret to scan")
    @PostMapping("/totp/enrol")
    TotpEnrolment startTotpEnrolment(@Valid @RequestBody ChallengeRequest request) {
        return signIn.startTotpEnrolment(request.challengeId());
    }

    @Operation(operationId = "verifyTotp", summary = "Enter an authenticator or recovery code; starts the session",
            description = "Right after enrolment the answer includes recovery codes, shown once.")
    @PostMapping("/totp/verify")
    SessionResponse verifyTotp(@Valid @RequestBody CodeRequest request, HttpServletResponse response) {
        TotpResult result = signIn.verifyTotp(request.challengeId(), request.code());
        return session(result.tokens(), result.recoveryCodes(), response);
    }

    @Operation(operationId = "refreshSession", summary = "New access token from the refresh cookie")
    @PostMapping("/token/refresh")
    SessionResponse refresh(@CookieValue(name = "${factoryhub.iam.policy.session.cookie-name}", required = false)
            String refreshToken, HttpServletResponse response) {
        // A failed refresh leaves the cookie alone: when two tabs refresh at once, the loser must not
        // delete the cookie the winner has just received.
        return session(tokens.refresh(refreshToken), List.of(), response);
    }

    @Operation(operationId = "logout", summary = "End this session")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@CookieValue(name = "${factoryhub.iam.policy.session.cookie-name}", required = false)
            String refreshToken, HttpServletResponse response) {
        tokens.endSession(refreshToken);
        clearCookie(response);
    }

    @Operation(operationId = "requestPasswordReset", summary = "Email a password reset link",
            description = "Always answers 202, whether or not the email has an account.")
    @PostMapping("/password-reset")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void requestPasswordReset(@Valid @RequestBody EmailRequest request, HttpServletRequest http) {
        links.requestPasswordReset(request.email(), http.getRemoteAddr());
    }

    @Operation(operationId = "completePasswordReset", summary = "Set a new password from a reset link")
    @PostMapping("/password-reset/complete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void completePasswordReset(@Valid @RequestBody PasswordResetRequest request) {
        accounts.completePasswordReset(request.token(), request.password());
    }

    private SessionResponse session(IssuedTokens issued, List<String> recoveryCodes, HttpServletResponse response) {
        Duration maxAge = Duration.between(Instant.now(), issued.refreshExpiresAt());
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(issued.refreshToken(), maxAge).toString());
        return new SessionResponse(issued.accessToken(), issued.expiresInSeconds(), MeController.view(issued.user()),
                recoveryCodes);
    }

    private void clearCookie(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString());
    }

    private ResponseCookie cookie(String value, Duration maxAge) {
        return ResponseCookie.from(properties.session().cookieName(), value)
                .httpOnly(true)
                .secure(properties.session().cookieSecure())
                .sameSite("Strict")
                .path(COOKIE_PATH)
                .maxAge(maxAge)
                .build();
    }

    record LinkRequest(@NotBlank @Email @Size(max = 254) String email, @NotNull Audience audience) {
    }

    record EmailRequest(@NotBlank @Email @Size(max = 254) String email) {
    }

    record TokenRequest(@NotBlank @Size(max = 200) String token) {
    }

    record LoginRequest(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 512) String password) {

        @Override
        public String toString() {
            return "LoginRequest[email=" + email + "]";
        }
    }

    record StaffSignUpRequest(@NotBlank @Size(max = 200) String token, @NotBlank @Size(max = 512) String password,
            @Size(max = 20) String mobile) {

        @Override
        public String toString() {
            return "StaffSignUpRequest[]";
        }
    }

    record MemberSignUpRequest(@NotBlank @Size(max = 200) String token, @NotBlank @Size(max = 512) String password,
            @Size(max = 20) String mobile, OtpChannel otpChannel) {

        @Override
        public String toString() {
            return "MemberSignUpRequest[]";
        }
    }

    record PasswordResetRequest(@NotBlank @Size(max = 200) String token, @NotBlank @Size(max = 512) String password) {

        @Override
        public String toString() {
            return "PasswordResetRequest[]";
        }
    }

    record ChallengeRequest(@NotNull UUID challengeId) {
    }

    record SendOtpRequest(@NotNull UUID challengeId, OtpChannel channel) {
    }

    record CodeRequest(@NotNull UUID challengeId, @NotBlank @Size(max = 20) String code) {
    }

    /**
     * @param recoveryCodes one-time recovery codes, only right after authenticator set-up; show once
     */
    @Schema(requiredProperties = {"accessToken", "expiresIn", "user", "recoveryCodes"})
    record SessionResponse(String accessToken, long expiresIn, MeController.MeView user, List<String> recoveryCodes) {
    }
}

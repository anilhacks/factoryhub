package com.efactory.hub.iam;

import com.efactory.hub.iam.account.AccountStatus;
import com.efactory.hub.iam.account.PasswordPolicy;
import com.efactory.hub.iam.account.UserAccount;
import com.efactory.hub.iam.account.UserAccountRepository;
import com.efactory.hub.iam.link.LinkService;
import com.efactory.hub.iam.signin.SignInService;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Customer and vendor sign-up from an emailed link (FR-CO-01, FR-CO-01a, FR-VO-01, FR-VO-01a).
 * The Customer and Vendor modules own the sign-up form: they call {@link #claim} first, create their
 * company record, then call {@link #signUp} in the same transaction to create the login.
 */
@Service
public class Registration {

    private final LinkService links;
    private final UserAccountRepository users;
    private final PasswordPolicy passwordPolicy;
    private final PasswordEncoder passwords;
    private final SignInService signIn;
    private final AuditTrail audit;

    Registration(LinkService links, UserAccountRepository users, PasswordPolicy passwordPolicy,
            PasswordEncoder passwords, SignInService signIn, AuditTrail audit) {
        this.links = links;
        this.users = users;
        this.passwordPolicy = passwordPolicy;
        this.passwords = passwords;
        this.signIn = signIn;
        this.audit = audit;
    }

    /**
     * Checks a registration link for this audience and returns who it was sent to.
     * Fails with LINK_INVALID, LINK_EXPIRED, LINK_USED, LINK_REPLACED or EMAIL_ALREADY_REGISTERED.
     * Call it before creating anything, so a bad password or link creates no company record.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public LinkClaim claim(String token, Audience audience, String password) {
        LinkClaim claim = links.claim(token, audience);
        if (users.existsByEmail(claim.email())) {
            throw new BusinessException("EMAIL_ALREADY_REGISTERED", HttpStatus.CONFLICT,
                    "This email already has an factoryHub account. Sign in instead");
        }
        passwordPolicy.check(password, claim.email());
        return claim;
    }

    /**
     * Creates the account owner (CUSTOMER_SUPER_ADMIN or VENDOR_SUPER_ADMIN) for the company just
     * created, uses up the link, and sends the verification code by the chosen channel (D-03).
     * The emailed link already proves the email address.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public SignUpResult signUp(LinkClaim claim, ExternalSignUp signUp) {
        Instant now = Instant.now();
        String ownerRole = switch (claim.audience()) {
            case CUSTOMER -> "CUSTOMER_SUPER_ADMIN";
            case VENDOR -> "VENDOR_SUPER_ADMIN";
            default -> throw new IllegalArgumentException("Only customers and vendors sign up through this path");
        };
        UserAccount user = new UserAccount(claim.email(), signUp.displayName(), claim.audience(), signUp.tenantId(),
                AccountStatus.PENDING_VERIFICATION);
        user.setMobile(signUp.mobile());
        user.setPasswordHash(passwords.encode(signUp.password()));
        user.setEmailVerifiedAt(now);
        user.setPreferredOtpChannel(signUp.otpChannel() == null ? OtpChannel.EMAIL : signUp.otpChannel());
        user.grant(ownerRole, null, now);
        users.saveAndFlush(user);
        links.consume(claim.linkId(), user.getId());
        audit.recordAs(user.getId(), "USER_REGISTERED", "user_account", user.getId(), user.getTenantId(), null,
                user.auditView());
        return new SignUpResult(user.getId(), signIn.secondStep(user, user.getPreferredOtpChannel()));
    }
}

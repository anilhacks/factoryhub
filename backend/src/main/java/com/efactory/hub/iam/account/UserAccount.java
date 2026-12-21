package com.efactory.hub.iam.account;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.OtpChannel;
import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** A person who can sign in: factoryHub staff, a customer user or a vendor user (D-04). */
@Entity
@Table(name = "user_account", schema = "iam")
public class UserAccount extends AuditedEntity {

    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String displayName;

    private String mobile;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Audience audience;

    private UUID tenantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AccountStatus status;

    private String passwordHash;
    private Instant emailVerifiedAt;
    private Instant mobileVerifiedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "preferred_otp_channel", nullable = false)
    private OtpChannel preferredOtpChannel = OtpChannel.EMAIL;

    private int failedLoginCount;
    private Instant lockedUntil;
    private Instant otpLockedUntil;
    private String totpSecretEnc;
    private Instant totpEnabledAt;
    private Long totpLastStep;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_role", schema = "iam", joinColumns = @JoinColumn(name = "user_id"))
    private Set<RoleGrant> roles = new HashSet<>();

    protected UserAccount() {
    }

    public UserAccount(String email, String displayName, Audience audience, UUID tenantId, AccountStatus status) {
        this.email = email;
        this.displayName = displayName;
        this.audience = audience;
        this.tenantId = tenantId;
        this.status = status;
    }

    public Set<String> roleCodes() {
        Set<String> codes = new HashSet<>();
        roles.forEach(grant -> codes.add(grant.getRoleCode()));
        return codes;
    }

    public void grant(String roleCode, UUID grantedBy, Instant now) {
        roles.add(new RoleGrant(roleCode, now, grantedBy));
    }

    public void revoke(String roleCode) {
        roles.removeIf(grant -> grant.getRoleCode().equals(roleCode));
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    public boolean isOtpLocked(Instant now) {
        return otpLockedUntil != null && otpLockedUntil.isAfter(now);
    }

    public boolean isTotpEnabled() {
        return totpEnabledAt != null && totpSecretEnc != null;
    }

    public boolean isMobileVerified() {
        return mobileVerifiedAt != null;
    }

    /** Channels an OTP may go to: email always, mobile once a number is on record. */
    public List<OtpChannel> otpChannels() {
        return mobile == null ? List.of(OtpChannel.EMAIL) : List.of(OtpChannel.EMAIL, OtpChannel.MOBILE);
    }

    /** Records a wrong password; returns true if this failure locks the account. */
    public boolean recordFailedLogin(int maxFailures, Instant lockUntil) {
        failedLoginCount++;
        if (failedLoginCount >= maxFailures) {
            failedLoginCount = 0;
            lockedUntil = lockUntil;
            return true;
        }
        return false;
    }

    public void recordSuccessfulPassword() {
        failedLoginCount = 0;
        lockedUntil = null;
    }

    public void markVerified(OtpChannel channel, Instant now) {
        if (channel == OtpChannel.EMAIL && emailVerifiedAt == null) {
            emailVerifiedAt = now;
        }
        if (channel == OtpChannel.MOBILE && mobileVerifiedAt == null) {
            mobileVerifiedAt = now;
        }
        if (status == AccountStatus.PENDING_VERIFICATION) {
            status = AccountStatus.ACTIVE;
        }
    }

    /** Snapshot for the audit trail; never includes the password hash or secrets. */
    public Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("email", email);
        view.put("displayName", displayName);
        view.put("mobile", mobile);
        view.put("audience", audience);
        view.put("tenantId", tenantId);
        view.put("status", status);
        view.put("roles", roleCodes().stream().sorted().toList());
        view.put("totpEnabled", isTotpEnabled());
        return view;
    }

    public String getEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getMobile() {
        return mobile;
    }

    /** Setting a different number clears its verification (FR-NT-04). */
    public void setMobile(String mobile) {
        if (mobile == null ? this.mobile != null : !mobile.equals(this.mobile)) {
            this.mobileVerifiedAt = null;
        }
        this.mobile = mobile;
    }

    public Audience getAudience() {
        return audience;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public void setStatus(AccountStatus status) {
        this.status = status;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public Instant getEmailVerifiedAt() {
        return emailVerifiedAt;
    }

    public void setEmailVerifiedAt(Instant emailVerifiedAt) {
        this.emailVerifiedAt = emailVerifiedAt;
    }

    public OtpChannel getPreferredOtpChannel() {
        return preferredOtpChannel;
    }

    public void setPreferredOtpChannel(OtpChannel preferredOtpChannel) {
        this.preferredOtpChannel = preferredOtpChannel;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public void setOtpLockedUntil(Instant otpLockedUntil) {
        this.otpLockedUntil = otpLockedUntil;
    }

    public String getTotpSecretEnc() {
        return totpSecretEnc;
    }

    public void enableTotp(String secretEnc, Instant now) {
        this.totpSecretEnc = secretEnc;
        this.totpEnabledAt = now;
        this.totpLastStep = null;
    }

    public Long getTotpLastStep() {
        return totpLastStep;
    }

    public void setTotpLastStep(Long totpLastStep) {
        this.totpLastStep = totpLastStep;
    }
}

package com.efactory.hub.vendor.internal;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.CompanyDuplicateCheck.Finding;
import com.efactory.hub.iam.ExternalSignUp;
import com.efactory.hub.iam.LinkClaim;
import com.efactory.hub.iam.OtpChannel;
import com.efactory.hub.iam.Registration;
import com.efactory.hub.iam.SignUpResult;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.text.Normalise;
import com.efactory.hub.shared.verification.TaxIdFormats;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.vendor.VendorApplied;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

/**
 * Vendor registration from a link (FR-VO-01, FR-VO-01a), basic details only (D-17): company, contact,
 * mobile, GSTIN and factory location. The vendor becomes Applied; the full application is ST-09.6.
 */
@Service
class VendorSignUpService {

    private final Registration registration;
    private final VendorRepository vendors;
    private final VendorContactRepository contacts;
    private final VendorStatusHistoryRepository history;
    private final VendorDuplicates duplicates;
    private final AuditTrail audit;
    private final ApplicationEventPublisher events;
    private final NotificationSender notifications;
    private final UserDirectory directory;
    private final String vendorInbox;

    VendorSignUpService(Registration registration, VendorRepository vendors, VendorContactRepository contacts,
            VendorStatusHistoryRepository history, VendorDuplicates duplicates, AuditTrail audit,
            ApplicationEventPublisher events, NotificationSender notifications, UserDirectory directory,
            @Value("${factoryhub.inbox.vendor-management}") String vendorInbox) {
        this.registration = registration;
        this.vendors = vendors;
        this.contacts = contacts;
        this.history = history;
        this.duplicates = duplicates;
        this.audit = audit;
        this.events = events;
        this.notifications = notifications;
        this.directory = directory;
        this.vendorInbox = vendorInbox;
    }

    @Transactional
    public SignUpResult signUp(VendorSignUp form) {
        LinkClaim claim = registration.claim(form.token(), Audience.VENDOR, form.password());
        String mobile = Normalise.indianMobile(form.mobile());
        String gstin = form.gstin().trim().toUpperCase(Locale.ROOT);
        if (!TaxIdFormats.isValidGstin(gstin)) {
            throw new BusinessException("GSTIN_INVALID", HttpStatus.BAD_REQUEST, "Enter a valid 15-character GSTIN");
        }
        String companyName = form.companyName().trim();
        Optional<Finding> finding = duplicates.find(companyName, mobile, gstin);
        if (finding.isPresent() && finding.get().exact()) {
            throw new BusinessException("DUPLICATE_VENDOR", HttpStatus.CONFLICT, finding.get().reason()
                    + ". Contact factoryHub if this is your company");
        }

        Instant now = Instant.now();
        Vendor vendor = new Vendor(companyName, gstin, form.factoryLocation().trim(),
                claim.invited() ? CompanySource.INVITED : CompanySource.SELF_REGISTERED, claim.invitedBy());
        finding.ifPresent(likely -> vendor.flagPossibleDuplicate(likely.reason()));
        vendors.saveAndFlush(vendor);
        VendorContact contact = contacts.save(new VendorContact(vendor.getId(), form.contactName().trim(),
                claim.email(), mobile, true));
        history.save(new VendorStatusHistory(vendor.getId(), null, VendorStatus.APPLIED,
                claim.invited() ? "Registered from invitation" : "Self-registered", now, null));

        SignUpResult result = registration.signUp(claim, new ExternalSignUp(vendor.getId(), form.contactName().trim(),
                mobile, form.password(), form.otpChannel()));
        contact.linkUser(result.userId());

        audit.recordAs(result.userId(), "VENDOR_APPLIED", "vendor", vendor.getId(), vendor.getId(), null,
                vendor.auditView());
        events.publishEvent(new VendorApplied(vendor.getId(), companyName, claim.invitedBy(), vendor.isDuplicateFlag()));
        notifyVendorManagement(vendor, claim);
        return result;
    }

    private void notifyVendorManagement(Vendor vendor, LinkClaim claim) {
        String to = directory.find(claim.invitedBy()).map(UserDirectory.Contact::email).orElse(vendorInbox);
        String body = """
                %s has registered with factoryHub as a vendor and is waiting for validation.

                GSTIN: %s
                Source: %s%s
                """.formatted(vendor.getCompanyName(), vendor.getGstin(),
                claim.invited() ? "your invitation" : "self-registration",
                vendor.isDuplicateFlag() ? "\nPossible duplicate: check before validating." : "");
        EmailMessage message = new EmailMessage(to, "New vendor application: " + vendor.getCompanyName(), body);
        AfterCommit.run(() -> notifications.send(message));
    }

    record VendorSignUp(String token, String companyName, String contactName, String mobile, String gstin,
            String factoryLocation, String password, OtpChannel otpChannel) {

        @Override
        public String toString() {
            return "VendorSignUp[companyName=" + companyName + "]";
        }
    }
}

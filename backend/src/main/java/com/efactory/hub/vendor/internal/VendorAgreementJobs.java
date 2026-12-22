package com.efactory.hub.vendor.internal;

import com.efactory.hub.iam.Permissions;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.workflow.WorkflowEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/**
 * Daily agreement checks (ST-12.3, ST-03.5, D-36): unsigned agreements of a vendor on hold are chased every
 * few days; 30 days before an agreement ends a renewal task opens; an agreement that has ended expires.
 */
@Component
class VendorAgreementJobs {

    private static final Logger log = LoggerFactory.getLogger(VendorAgreementJobs.class);
    private static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    private final VendorAgreementRepository agreements;
    private final VendorRepository vendors;
    private final VendorOnboardingService onboarding;
    private final WorkflowEngine workflow;
    private final AuditTrail audit;
    private final NotificationSender notifications;
    private final VendorValidationProperties properties;
    private final String vendorInbox;

    VendorAgreementJobs(VendorAgreementRepository agreements, VendorRepository vendors,
            VendorOnboardingService onboarding, WorkflowEngine workflow, AuditTrail audit,
            NotificationSender notifications, VendorValidationProperties properties,
            @Value("${factoryhub.inbox.vendor-management}") String vendorInbox) {
        this.agreements = agreements;
        this.vendors = vendors;
        this.onboarding = onboarding;
        this.workflow = workflow;
        this.audit = audit;
        this.notifications = notifications;
        this.properties = properties;
        this.vendorInbox = vendorInbox;
    }

    @Scheduled(cron = "${factoryhub.vendor.agreements.check-cron:0 40 6 * * *}", zone = "Asia/Kolkata")
    @Transactional
    public void daily() {
        int[] counts = run(VendorValidationRules.today(), Instant.now());
        if (counts[0] + counts[1] + counts[2] > 0) {
            log.info("Vendor agreements: {} reminders, {} renewal tasks, {} expired", counts[0], counts[1], counts[2]);
        }
    }

    /** Reminders, renewal tasks and expiry as of {@code today}; returns the three counts. */
    @Transactional
    public int[] run(LocalDate today, Instant now) {
        Duration every = properties.agreements().reminderEvery();
        int reminded = 0;
        for (VendorAgreement agreement : agreements.findAwaitingSignature()) {
            Vendor vendor = vendors.findById(agreement.getVendorId()).orElse(null);
            if (vendor == null || vendor.getStatus() != VendorStatus.AGREEMENT_ON_HOLD) {
                continue;
            }
            Instant last = agreement.getLastRemindedAt() != null ? agreement.getLastRemindedAt()
                    : agreement.getCreatedAt();
            if (last != null && last.plus(every).isAfter(now)) {
                continue;
            }
            agreement.reminded(now);
            onboarding.tellVendor(vendor.getId(), "Reminder: please sign your factoryHub " + agreement.getKind().title(),
                    """
                    The %s for %s is still waiting for your signed copy. Your portal opens for RFQs once all
                    four agreements are signed and checked.

                    Sign in to factoryHub, open Agreements and upload the signed copy.
                    """.formatted(agreement.getKind().title(), vendor.getCompanyName()));
            reminded++;
        }
        int renewals = 0;
        for (VendorAgreement agreement : agreements.findVerifiedEndingBeforeNotReminded(
                today.plus(properties.agreements().renewalNotice()))) {
            Vendor vendor = vendors.findById(agreement.getVendorId()).orElse(null);
            if (vendor == null) {
                continue;
            }
            agreement.renewalReminded(now);
            workflow.openTask(VendorApplicationService.WORKFLOW, VendorApplicationService.ref(vendor),
                    VendorValidationService.renewTask(agreement.getKind()), "Renew " + agreement.getKind().title()
                            + " (ends " + LONG_DATE.format(agreement.getValidUntil()) + ")",
                    Permissions.VENDOR_MANAGE, Duration.ofDays(7), VendorValidationService.ESCALATE);
            EmailMessage message = new EmailMessage(vendorInbox, "Renew the " + agreement.getKind().title() + " of "
                    + vendor.getCompanyName(), "The " + agreement.getKind().title() + " of " + vendor.getCompanyName()
                    + " ends on " + LONG_DATE.format(agreement.getValidUntil())
                    + ". Start the renewal in factoryHub.\n");
            AfterCommit.run(() -> notifications.send(message));
            renewals++;
        }
        int expired = 0;
        for (VendorAgreement agreement : agreements.findVerifiedEnded(today)) {
            Map<String, Object> before = agreement.auditView();
            agreement.expired();
            audit.recordSystem("VENDOR_AGREEMENT_EXPIRED", "vendor", agreement.getVendorId(), agreement.getVendorId(),
                    before, agreement.auditView());
            expired++;
        }
        return new int[] {reminded, renewals, expired};
    }
}

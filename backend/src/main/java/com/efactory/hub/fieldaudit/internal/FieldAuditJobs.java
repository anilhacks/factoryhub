package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.iam.Permissions;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.vendor.VendorOnboarding;
import com.efactory.hub.vendor.VendorOnboarding.VendorSnapshot;
import com.efactory.hub.workflow.RecordRef;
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
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * Daily field audit timers (FR-VO-10, FR-VO-12, D-36): CAPA due-date reminders to the vendor and Vendor
 * Management, and tasks ahead of machine calibration and certificate expiry dates.
 */
@Component
class FieldAuditJobs {

    private static final Logger log = LoggerFactory.getLogger(FieldAuditJobs.class);
    private static final List<String> ESCALATE = List.of("FACTORY_HUB_VENDOR_MANAGER");

    private final CapaRepository capas;
    private final MachineCheckRepository machineChecks;
    private final CertificateRepository certificates;
    private final AuditRepository audits;
    private final VendorOnboarding vendors;
    private final WorkflowEngine workflow;
    private final NotificationSender notifications;
    private final FieldAuditProperties properties;
    private final String vendorInbox;

    FieldAuditJobs(CapaRepository capas, MachineCheckRepository machineChecks, CertificateRepository certificates,
            AuditRepository audits, VendorOnboarding vendors, WorkflowEngine workflow,
            NotificationSender notifications, FieldAuditProperties properties,
            @Value("${factoryhub.inbox.vendor-management}") String vendorInbox) {
        this.capas = capas;
        this.machineChecks = machineChecks;
        this.certificates = certificates;
        this.audits = audits;
        this.vendors = vendors;
        this.workflow = workflow;
        this.notifications = notifications;
        this.properties = properties;
        this.vendorInbox = vendorInbox;
    }

    @Scheduled(cron = "${factoryhub.field-audit.check-cron:0 50 6 * * *}", zone = "Asia/Kolkata")
    @Transactional
    public void daily() {
        int[] counts = run(FieldAuditRules.today(), Instant.now());
        if (counts[0] + counts[1] + counts[2] > 0) {
            log.info("Field audit: {} CAPA reminders, {} calibration tasks, {} certificate tasks",
                    counts[0], counts[1], counts[2]);
        }
    }

    /** Reminders and due-date tasks as of {@code today}; returns the CAPA, calibration and certificate counts. */
    @Transactional
    public int[] run(LocalDate today, Instant now) {
        int reminded = 0;
        for (Capa capa : capas.findByStatusAndDueOnLessThanEqualAndRemindedAtIsNull(Capa.Status.OPEN,
                today.plus(properties.capaReminderBefore()))) {
            VendorSnapshot vendor = vendors.vendor(capa.getVendorId());
            String due = FieldAuditService.DATE.format(capa.getDueOn());
            vendors.tellVendor(vendor.id(), "Reminder: corrective action due " + due,
                    "Your corrective action is due by " + due + ":\n\n" + capa.getFindings()
                            + "\n\nPlease let Vendor Management know when it is complete so a re-audit can be booked."
                            + "\n\nRegards,\nfactoryHub Vendor Management");
            EmailMessage toTeam = new EmailMessage(vendorInbox, "CAPA due " + due + ": " + vendor.label(),
                    vendor.companyName() + " must complete its corrective action by " + due
                            + ". Book the re-audit in factoryHub.");
            AfterCommit.run(() -> notifications.send(toTeam));
            capa.reminded(now);
            reminded++;
        }

        LocalDate horizon = today.plus(properties.dueDateNotice());
        int calibrations = 0;
        for (MachineCheck check : machineChecks.findCalibrationDueBy(horizon)) {
            UUID vendorId = audits.findById(check.getAuditId()).orElseThrow().getVendorId();
            openTask(vendorId, "calibration-due", "Calibration due " + FieldAuditService.DATE.format(
                    check.getCalibrationDue()) + ": " + check.getMachineType() + " (" + check.getMake() + ")",
                    check.getCalibrationDue(), today);
            check.reminded(now);
            calibrations++;
        }
        int expiring = 0;
        for (Certificate certificate : certificates.findExpiringBy(horizon)) {
            UUID vendorId = audits.findById(certificate.getAuditId()).orElseThrow().getVendorId();
            openTask(vendorId, "certificate-expiry", "Certificate expires " + FieldAuditService.DATE.format(
                    certificate.getExpiresOn()) + ": " + certificate.getName(), certificate.getExpiresOn(), today);
            certificate.reminded(now);
            expiring++;
        }
        return new int[] {reminded, calibrations, expiring};
    }

    private void openTask(UUID vendorId, String code, String title, LocalDate due, LocalDate today) {
        VendorSnapshot vendor = vendors.vendor(vendorId);
        long days = Math.max(1, ChronoUnit.DAYS.between(today, due));
        workflow.openTask(FieldAuditService.WORKFLOW, new RecordRef(vendorId, vendorId, vendor.label(),
                vendor.link()), code, title, Permissions.VENDOR_MANAGE, Duration.ofDays(days), ESCALATE);
    }
}

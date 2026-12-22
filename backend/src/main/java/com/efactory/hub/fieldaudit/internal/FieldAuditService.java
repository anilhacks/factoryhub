package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.Files;
import com.efactory.hub.fieldaudit.VendorLocationFlagged;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.AuditDecisionInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.CertificateInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.ChecklistScoreInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.GpsInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.LocationInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.MachineCheckInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.PhotoInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.SampleJobInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.ScheduleAuditInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.AuditDetailView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.VendorAuditsView;
import com.efactory.hub.fieldaudit.internal.SampleJobMeasurements.Measurement;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.iam.UserDirectory.Contact;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.vendor.VendorOnboarding;
import com.efactory.hub.vendor.VendorOnboarding.MachineResult;
import com.efactory.hub.vendor.VendorOnboarding.MachineSnapshot;
import com.efactory.hub.vendor.VendorOnboarding.VendorSnapshot;
import com.efactory.hub.workflow.RecordRef;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Site visits and technical audits of a vendor (EP-10, EP-11): scheduling, what the auditor records on site,
 * the decisions that move the vendor, the pre-qualification report and CAPA. Every change is audit-logged.
 */
@Service
class FieldAuditService {

    static final String WORKFLOW = "vendor-onboarding";
    static final String CAPA_TASK = "capa-reaudit";
    static final List<String> ESCALATE = List.of("FACTORY_HUB_ADMIN");
    static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, h:mm a", Locale.ENGLISH)
            .withZone(FieldAuditRules.INDIA);
    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    private static final Set<String> SITE_DECISIONS = Set.of("verify-location", "flag-location", "reject-location");
    private static final Set<String> TECHNICAL_DECISIONS = Set.of("approve-technical", "request-capa",
            "reject-vendor");
    private static final Set<String> SITE_STATUSES = Set.of("DESK_SCREENED", "LOCATION_FLAGGED");
    private static final Set<String> TECHNICAL_STATUSES = Set.of("PRE_QUALIFIED", "CAPA_REQUESTED");

    private final AuditRepository audits;
    private final ChecklistItemRepository items;
    private final AuditScoreRepository scores;
    private final EvidencePhotoRepository photos;
    private final MachineCheckRepository machineChecks;
    private final CertificateRepository certificates;
    private final SampleJobRepository sampleJobs;
    private final SampleJobMeasurements measurements;
    private final CapaRepository capas;
    private final FieldAuditRules rules;
    private final FieldAuditPresenter presenter;
    private final PrequalificationReport report;
    private final VendorOnboarding vendors;
    private final WorkflowEngine workflow;
    private final Files files;
    private final UserDirectory directory;
    private final NotificationSender notifications;
    private final AuditTrail auditTrail;
    private final ApplicationEventPublisher events;
    private final FieldAuditProperties properties;

    FieldAuditService(AuditRepository audits, ChecklistItemRepository items, AuditScoreRepository scores,
            EvidencePhotoRepository photos, MachineCheckRepository machineChecks, CertificateRepository certificates,
            SampleJobRepository sampleJobs, SampleJobMeasurements measurements, CapaRepository capas,
            FieldAuditRules rules, FieldAuditPresenter presenter, PrequalificationReport report,
            VendorOnboarding vendors, WorkflowEngine workflow, Files files, UserDirectory directory,
            NotificationSender notifications, AuditTrail auditTrail, ApplicationEventPublisher events,
            FieldAuditProperties properties) {
        this.audits = audits;
        this.items = items;
        this.scores = scores;
        this.photos = photos;
        this.machineChecks = machineChecks;
        this.certificates = certificates;
        this.sampleJobs = sampleJobs;
        this.measurements = measurements;
        this.capas = capas;
        this.rules = rules;
        this.presenter = presenter;
        this.report = report;
        this.vendors = vendors;
        this.workflow = workflow;
        this.files = files;
        this.directory = directory;
        this.notifications = notifications;
        this.auditTrail = auditTrail;
        this.events = events;
        this.properties = properties;
    }

    // ---- Reading -----------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<FieldAuditViews.AuditSummaryView> calendar(LocalDate from, LocalDate to, boolean mine) {
        Caller.requireAnyPermission(Permissions.VENDOR_AUDIT, Permissions.VENDOR_MANAGE);
        LocalDate start = from == null ? FieldAuditRules.today().minusDays(7) : from;
        LocalDate end = to == null ? start.plusDays(60) : to;
        if (end.isBefore(start) || end.isAfter(start.plusDays(370))) {
            throw new BusinessException("INVALID_RANGE", HttpStatus.BAD_REQUEST,
                    "Choose an end date on or after the start, at most a year later");
        }
        UUID me = Caller.requireUserId();
        return audits.findByScheduledForBetweenOrderByScheduledFor(
                        start.atStartOfDay(FieldAuditRules.INDIA).toInstant(),
                        end.plusDays(1).atStartOfDay(FieldAuditRules.INDIA).toInstant())
                .stream()
                .filter(audit -> !mine || audit.getAuditorUserId().equals(me))
                .map(presenter::summary)
                .toList();
    }

    @Transactional(readOnly = true)
    public AuditDetailView detail(UUID auditId) {
        Caller.requireAnyPermission(Permissions.VENDOR_AUDIT, Permissions.VENDOR_VIEW);
        return presenter.detail(find(auditId));
    }

    @Transactional(readOnly = true)
    public VendorAuditsView forVendor(UUID vendorId) {
        Caller.requireAnyPermission(Permissions.VENDOR_VIEW, Permissions.VENDOR_AUDIT);
        return presenter.vendorAudits(vendorId);
    }

    // ---- Scheduling ----------------------------------------------------------------------------------

    /**
     * Books the site visit (from Desk screened or Location flagged) or the technical audit (from
     * Pre-qualified or CAPA requested), tells the vendor the date and agenda and the auditor the visit
     * (ST-10.1). An auditor already booked that day needs {@code confirmDoubleBooking}.
     */
    @Transactional
    public AuditDetailView schedule(UUID vendorId, ScheduleAuditInput input) {
        Caller.requirePermission(Permissions.VENDOR_MANAGE);
        VendorSnapshot vendor = vendors.vendor(vendorId);
        Audit.Kind kind = nextKind(vendor.status());
        if (kind == null) {
            throw new BusinessException("VENDOR_NOT_READY_FOR_AUDIT", HttpStatus.CONFLICT,
                    "A " + vendor.statusName().toLowerCase(Locale.ROOT) + " vendor cannot be booked for an audit");
        }
        Contact auditor = directory.activeStaffWithPermission(Permissions.VENDOR_AUDIT).stream()
                .filter(contact -> contact.userId().equals(input.auditorUserId()))
                .findFirst()
                .orElseThrow(() -> new BusinessException("NOT_AN_AUDITOR", HttpStatus.BAD_REQUEST,
                        "Choose an active staff user who may audit vendors"));
        LocalDate day = input.scheduledFor().atZone(FieldAuditRules.INDIA).toLocalDate();
        if (day.isBefore(FieldAuditRules.today())) {
            throw new BusinessException("AUDIT_DATE_PAST", HttpStatus.BAD_REQUEST, "Choose today or a later date");
        }
        List<Audit> sameDay = audits.findByAuditorUserIdAndStatusAndScheduledForBetween(auditor.userId(),
                Audit.Status.SCHEDULED, day.atStartOfDay(FieldAuditRules.INDIA).toInstant(),
                day.plusDays(1).atStartOfDay(FieldAuditRules.INDIA).toInstant());
        if (!sameDay.isEmpty() && !Boolean.TRUE.equals(input.confirmDoubleBooking())) {
            throw new BusinessException("AUDITOR_DOUBLE_BOOKED", HttpStatus.CONFLICT,
                    auditor.displayName() + " already has " + sameDay.size() + " audit"
                            + (sameDay.size() == 1 ? "" : "s") + " on " + DATE.format(day)
                            + ". Confirm to book anyway.");
        }

        String action = kind == Audit.Kind.SITE ? "schedule-site-visit" : "schedule-technical-audit";
        vendors.move(vendorId, action, null);
        if (kind == Audit.Kind.TECHNICAL) {
            closeOpenCapa(vendorId);
        }
        Audit audit = audits.save(new Audit(vendorId, kind, input.scheduledFor(), auditor.userId(),
                clean(input.agenda())));
        auditTrail.record("FIELD_AUDIT_SCHEDULED", "field_audit", audit.getId(), vendorId, null, audit.auditView());

        String what = kind == Audit.Kind.SITE ? "site visit" : "technical audit";
        String when = WHEN.format(input.scheduledFor());
        vendors.tellVendor(vendorId, "factoryHub " + what + " on " + DATE.format(day),
                "A factoryHub auditor will visit your factory on " + when + " for the " + what + "."
                        + (audit.getAgenda() == null ? "" : "\n\nAgenda:\n" + audit.getAgenda())
                        + "\n\nPlease make sure the factory, your machines and the original documents are available."
                        + "\n\nRegards,\nfactoryHub Vendor Management");
        EmailMessage toAuditor = new EmailMessage(auditor.email(), "Audit booked: " + vendor.label() + " on "
                + DATE.format(day), "Hello " + auditor.displayName() + ",\n\nYou are booked for the " + what
                + " of " + vendor.companyName() + " on " + when + ".\nFactory: " + vendor.factoryAddress()
                + "\n\nOpen the audit in factoryHub to record it on site.");
        AfterCommit.run(() -> notifications.send(toAuditor));
        return presenter.detail(audit);
    }

    // ---- Site visit ----------------------------------------------------------------------------------

    @Transactional
    public AuditDetailView saveLocation(UUID auditId, LocationInput input) {
        Audit audit = editable(auditId, Audit.Kind.SITE);
        Map<String, Object> before = audit.auditView();
        audit.location(input.matchesRegistration(), input.matchesElectricityBill(), input.matchesFactoryLicence(),
                clean(input.note()));
        auditTrail.record("FIELD_AUDIT_LOCATION_CHECKED", "field_audit", audit.getId(), audit.getVendorId(), before,
                audit.auditView());
        return presenter.detail(audit);
    }

    @Transactional
    public AuditDetailView saveGps(UUID auditId, GpsInput input) {
        Audit audit = editable(auditId, Audit.Kind.SITE);
        Map<String, Object> before = audit.auditView();
        audit.gps(input.latitude(), input.longitude(), input.accuracyM(),
                input.capturedAt() == null ? Instant.now() : input.capturedAt());
        auditTrail.record("FIELD_AUDIT_GPS_CAPTURED", "field_audit", audit.getId(), audit.getVendorId(), before,
                audit.auditView());
        return presenter.detail(audit);
    }

    @Transactional
    public AuditDetailView addPhoto(UUID auditId, PhotoInput input) {
        Audit audit = editable(auditId, null);
        files.requireUsable(input.fileId(), FilePurpose.AUDIT_EVIDENCE, null);
        EvidencePhoto photo = photos.save(new EvidencePhoto(audit.getId(), input.fileId(), clean(input.caption()),
                input.latitude(), input.longitude(), input.takenAt() == null ? Instant.now() : input.takenAt()));
        auditTrail.record("FIELD_AUDIT_PHOTO_ADDED", "field_audit", audit.getId(), audit.getVendorId(), null,
                photo.auditView());
        return presenter.detail(audit);
    }

    @Transactional
    public AuditDetailView removePhoto(UUID auditId, UUID photoId) {
        Audit audit = editable(auditId, null);
        EvidencePhoto photo = photos.findById(photoId).filter(found -> found.getAuditId().equals(auditId))
                .orElseThrow(() -> new BusinessException("PHOTO_NOT_FOUND", HttpStatus.NOT_FOUND, "Photo not found"));
        photos.delete(photo);
        auditTrail.record("FIELD_AUDIT_PHOTO_REMOVED", "field_audit", audit.getId(), audit.getVendorId(),
                photo.auditView(), null);
        return presenter.detail(audit);
    }

    /**
     * Scores checklist items 0 to 5: infrastructure on a site visit, QMS on a technical audit. Infrastructure
     * scores may still change after the location is verified, until pre-qualification.
     */
    @Transactional
    public AuditDetailView saveScores(UUID auditId, List<ChecklistScoreInput> input) {
        Caller.requirePermission(Permissions.VENDOR_AUDIT);
        Audit audit = find(auditId);
        if (!FieldAuditPresenter.scoresEditable(audit)) {
            throw closed();
        }
        ChecklistItem.Kind kind = FieldAuditRules.checklistOf(audit.getKind());
        for (ChecklistScoreInput line : input) {
            ChecklistItem item = items.findById(line.itemId()).filter(found -> found.getKind() == kind)
                    .orElseThrow(() -> new BusinessException("CHECKLIST_ITEM_NOT_FOUND", HttpStatus.BAD_REQUEST,
                            "That checklist item does not belong to this audit"));
            if (line.photoFileId() != null) {
                files.requireUsable(line.photoFileId(), FilePurpose.AUDIT_EVIDENCE, null);
            }
            AuditScore score = scores.findByAuditIdAndItemId(audit.getId(), item.getId())
                    .orElseGet(() -> new AuditScore(audit.getId(), item.getId()));
            Map<String, Object> before = score.getVersion() == null ? null : score.auditView();
            score.update(line.score(), clean(line.note()), line.photoFileId());
            scores.save(score);
            auditTrail.record("FIELD_AUDIT_SCORED", "field_audit", audit.getId(), audit.getVendorId(), before,
                    score.auditView());
        }
        return presenter.detail(audit);
    }

    // ---- Technical audit -----------------------------------------------------------------------------

    @Transactional
    public AuditDetailView saveMachineCheck(UUID auditId, UUID machineId, MachineCheckInput input) {
        Audit audit = editable(auditId, Audit.Kind.TECHNICAL);
        MachineSnapshot machine = vendors.machines(audit.getVendorId()).stream()
                .filter(found -> found.id().equals(machineId)).findFirst()
                .orElseThrow(() -> new BusinessException("MACHINE_NOT_FOUND", HttpStatus.NOT_FOUND,
                        "The vendor did not declare that machine"));
        String calibration = blankToNull(input.calibrationStatus());
        if (calibration != null && !Set.of("CALIBRATED", "DUE_SOON", "OVERDUE", "NOT_REQUIRED").contains(calibration)) {
            throw new BusinessException("INVALID_CALIBRATION_STATUS", HttpStatus.BAD_REQUEST,
                    "Calibration is CALIBRATED, DUE_SOON, OVERDUE or NOT_REQUIRED");
        }
        MachineCheck check = machineChecks.findByAuditIdAndMachineId(auditId, machineId)
                .orElseGet(() -> new MachineCheck(auditId, machineId, machine.machineType(), machine.make(),
                        machine.model()));
        Map<String, Object> before = check.getVersion() == null ? null : check.auditView();
        check.update(input.present(), clean(input.precisionLimit()), calibration, input.calibrationDue(),
                clean(input.note()));
        machineChecks.save(check);
        auditTrail.record("FIELD_AUDIT_MACHINE_CHECKED", "field_audit", audit.getId(), audit.getVendorId(), before,
                check.auditView());
        return presenter.detail(audit);
    }

    @Transactional
    public AuditDetailView addCertificate(UUID auditId, CertificateInput input) {
        Audit audit = editable(auditId, Audit.Kind.TECHNICAL);
        Certificate.Kind kind = parse(Certificate.Kind.class, input.kind(), "INVALID_CERTIFICATE_KIND");
        files.requireUsable(input.fileId(), FilePurpose.AUDIT_DOCUMENT, null);
        Certificate certificate = certificates.save(new Certificate(auditId, kind, input.name().trim(),
                input.fileId(), input.expiresOn()));
        auditTrail.record("FIELD_AUDIT_CERTIFICATE_ADDED", "field_audit", audit.getId(), audit.getVendorId(), null,
                certificate.auditView());
        return presenter.detail(audit);
    }

    @Transactional
    public AuditDetailView removeCertificate(UUID auditId, UUID certificateId) {
        Audit audit = editable(auditId, Audit.Kind.TECHNICAL);
        Certificate certificate = certificates.findById(certificateId)
                .filter(found -> found.getAuditId().equals(auditId))
                .orElseThrow(() -> new BusinessException("CERTIFICATE_NOT_FOUND", HttpStatus.NOT_FOUND,
                        "Certificate not found"));
        certificates.delete(certificate);
        auditTrail.record("FIELD_AUDIT_CERTIFICATE_REMOVED", "field_audit", audit.getId(), audit.getVendorId(),
                certificate.auditView(), null);
        return presenter.detail(audit);
    }

    /** The sample job with its measurements, or the FAI report accepted instead (FR-VO-11). */
    @Transactional
    public AuditDetailView saveSampleJob(UUID auditId, SampleJobInput input) {
        Audit audit = editable(auditId, Audit.Kind.TECHNICAL);
        SampleJob.Mode mode = parse(SampleJob.Mode.class, input.mode(), "INVALID_SAMPLE_JOB_MODE");
        if (input.drawingFileId() != null) {
            files.requireUsable(input.drawingFileId(), FilePurpose.AUDIT_DOCUMENT, null);
        }
        if (input.faiFileId() != null) {
            files.requireUsable(input.faiFileId(), FilePurpose.AUDIT_DOCUMENT, null);
        }
        SampleJob job = sampleJobs.findByAuditId(auditId).orElseGet(() -> new SampleJob(auditId));
        Map<String, Object> before = job.getVersion() == null ? null : job.auditView();
        if (before != null) {
            before.put("measurements", measurements.of(job.getId()));
        }
        job.update(mode, input.description().trim(), input.drawingFileId(),
                mode == SampleJob.Mode.FAI ? input.faiFileId() : null);
        sampleJobs.saveAndFlush(job);
        List<Measurement> measured = mode == SampleJob.Mode.FAI ? List.of() : input.measurements().stream()
                .map(line -> new Measurement(line.characteristic().trim(), line.nominal(), line.lowerTolerance(),
                        line.upperTolerance(), line.measured()))
                .toList();
        measurements.replace(job.getId(), measured);
        Map<String, Object> after = job.auditView();
        after.put("measurements", measured);
        auditTrail.record("FIELD_AUDIT_SAMPLE_JOB_SAVED", "field_audit", audit.getId(), audit.getVendorId(), before,
                after);
        return presenter.detail(audit);
    }

    // ---- Decisions -----------------------------------------------------------------------------------

    /**
     * Decides a scheduled audit and moves the vendor (ST-10.4, ST-11.4): the workflow checks the permission,
     * the reason and the gate (site evidence complete; technical audit passed).
     */
    @Transactional
    public AuditDetailView decide(UUID auditId, AuditDecisionInput input) {
        Audit audit = find(auditId);
        if (audit.getStatus() != Audit.Status.SCHEDULED) {
            throw closed();
        }
        String action = input.action().trim();
        Set<String> allowed = audit.getKind() == Audit.Kind.SITE ? SITE_DECISIONS : TECHNICAL_DECISIONS;
        if (!allowed.contains(action)) {
            throw new BusinessException("ACTION_NOT_FOR_AUDIT", HttpStatus.BAD_REQUEST,
                    "That decision does not apply to a " + (audit.getKind() == Audit.Kind.SITE ? "site visit"
                            : "technical audit"));
        }
        UUID vendorId = audit.getVendorId();
        String reason = clean(input.reason());
        Map<String, Object> before = audit.auditView();
        if (clean(input.summary()) != null) {
            audit.summary(clean(input.summary()));
        }
        vendors.move(vendorId, action, reason);
        UUID me = Caller.requireUserId();
        Instant now = Instant.now();
        Audit.Outcome outcome = switch (action) {
            case "verify-location" -> Audit.Outcome.VERIFIED;
            case "flag-location" -> Audit.Outcome.FLAGGED;
            case "approve-technical" -> Audit.Outcome.APPROVED;
            case "request-capa" -> Audit.Outcome.CAPA;
            default -> Audit.Outcome.REJECTED;
        };
        audit.complete(outcome, reason, me, now);
        auditTrail.record("FIELD_AUDIT_DECIDED", "field_audit", audit.getId(), vendorId, before, audit.auditView());

        switch (action) {
            case "flag-location" -> {
                events.publishEvent(new VendorLocationFlagged(vendorId, reason, me));
                vendors.tellVendor(vendorId, "Your factory location needs clarification",
                        "During our site visit we could not confirm your factory location:\n\n" + reason
                                + "\n\nVendor Management will contact you to arrange a further visit."
                                + "\n\nRegards,\nfactoryHub Vendor Management");
            }
            case "reject-location", "reject-vendor" -> vendors.tellVendor(vendorId,
                    "Your factoryHub vendor application",
                    "After our audit we are unable to approve your company as a factoryHub vendor.\n\nReason: "
                            + reason + "\n\nRegards,\nfactoryHub Vendor Management");
            case "approve-technical" -> {
                vendors.recordMachineResults(vendorId, machineChecks.findByAuditIdOrderByCreatedAt(auditId).stream()
                        .map(check -> new MachineResult(check.getMachineId(), check.isPresent(),
                                check.getPrecisionLimit(), check.getCalibrationStatus(), check.getCalibrationDue()))
                        .toList());
                vendors.tellVendor(vendorId, "Technical audit passed",
                        "Your factory passed the factoryHub technical audit. Vendor Management will contact you "
                                + "to agree rates and terms.\n\nRegards,\nfactoryHub Vendor Management");
            }
            case "request-capa" -> requestCapa(audit, reason);
            default -> {
            }
        }
        return presenter.detail(audit);
    }

    /** Approves pre-qualification and stores the report with the site photos (ST-10.5, FR-VO-08). */
    @Transactional
    public VendorAuditsView approvePrequalification(UUID vendorId) {
        Caller.requirePermission(Permissions.VENDOR_MANAGE);
        Audit site = rules.latest(vendorId, Audit.Kind.SITE)
                .filter(audit -> audit.getOutcome() == Audit.Outcome.VERIFIED)
                .orElseThrow(() -> new BusinessException("NO_VERIFIED_SITE_VISIT", HttpStatus.CONFLICT,
                        "The vendor's location has not been verified on a site visit"));
        vendors.move(vendorId, "approve-prequalification", null);
        Map<String, Object> before = site.auditView();
        FileInfo file = report.render(site, vendors.vendor(vendorId));
        site.report(file.id());
        auditTrail.record("FIELD_AUDIT_PREQUALIFIED", "field_audit", site.getId(), vendorId, before,
                site.auditView());
        vendors.tellVendor(vendorId, "Pre-qualification approved",
                "Your factory is pre-qualified. Vendor Management will book a technical audit of your machines, "
                        + "quality system and a sample job.\n\nRegards,\nfactoryHub Vendor Management");
        return presenter.vendorAudits(vendorId);
    }

    /**
     * Rejects the vendor outside an audit decision: after a flagged location (reject-location), or at a
     * later stage of validation (reject-vendor). An open audit is cancelled.
     */
    @Transactional
    public VendorAuditsView reject(UUID vendorId, String reason) {
        VendorSnapshot vendor = vendors.vendor(vendorId);
        String action = "LOCATION_FLAGGED".equals(vendor.status()) || "SITE_VISIT_SCHEDULED".equals(vendor.status())
                ? "reject-location" : "reject-vendor";
        String cleanReason = clean(reason);
        vendors.move(vendorId, action, cleanReason);
        UUID me = Caller.requireUserId();
        for (Audit.Kind kind : Audit.Kind.values()) {
            rules.open(vendorId, kind).ifPresent(audit -> {
                Map<String, Object> before = audit.auditView();
                audit.cancel(cleanReason, me, Instant.now());
                auditTrail.record("FIELD_AUDIT_CANCELLED", "field_audit", audit.getId(), vendorId, before,
                        audit.auditView());
            });
        }
        closeOpenCapa(vendorId);
        vendors.tellVendor(vendorId, "Your factoryHub vendor application",
                "We are unable to approve your company as a factoryHub vendor.\n\nReason: " + cleanReason
                        + "\n\nRegards,\nfactoryHub Vendor Management");
        return presenter.vendorAudits(vendorId);
    }

    private void requestCapa(Audit audit, String findings) {
        UUID vendorId = audit.getVendorId();
        LocalDate due = FieldAuditRules.today().plusDays(properties.capaDays());
        Capa capa = capas.save(new Capa(audit.getId(), vendorId, findings, due));
        auditTrail.record("FIELD_AUDIT_CAPA_REQUESTED", "field_audit", capa.getId(), vendorId, null, capa.auditView());
        VendorSnapshot vendor = vendors.vendor(vendorId);
        workflow.openTask(WORKFLOW, new RecordRef(vendorId, vendorId, vendor.label(), vendor.link()), CAPA_TASK,
                "Re-audit after CAPA due " + DATE.format(due), Permissions.VENDOR_MANAGE,
                Duration.ofDays(properties.capaDays()), ESCALATE);
        vendors.tellVendor(vendorId, "Corrective action requested by " + DATE.format(due),
                "Our technical audit found points to correct before we can approve your factory:\n\n" + findings
                        + "\n\nPlease complete the corrective action by " + DATE.format(due)
                        + ". We will then book a re-audit.\n\nRegards,\nfactoryHub Vendor Management");
    }

    private void closeOpenCapa(UUID vendorId) {
        UUID me = Caller.requireUserId();
        for (Capa capa : capas.findByVendorIdAndStatus(vendorId, Capa.Status.OPEN)) {
            Map<String, Object> before = capa.auditView();
            capa.close(me, Instant.now());
            auditTrail.record("FIELD_AUDIT_CAPA_CLOSED", "field_audit", capa.getId(), vendorId, before,
                    capa.auditView());
        }
        workflow.closeTasks(vendorId, CAPA_TASK, "Re-audit booked");
    }

    // ---- Helpers -------------------------------------------------------------------------------------

    private Audit editable(UUID auditId, Audit.Kind kind) {
        Caller.requirePermission(Permissions.VENDOR_AUDIT);
        Audit audit = find(auditId);
        if (kind != null && audit.getKind() != kind) {
            throw new BusinessException("WRONG_AUDIT_KIND", HttpStatus.BAD_REQUEST,
                    "This is recorded on a " + (kind == Audit.Kind.SITE ? "site visit" : "technical audit"));
        }
        if (audit.getStatus() != Audit.Status.SCHEDULED) {
            throw closed();
        }
        return audit;
    }

    private Audit find(UUID auditId) {
        return audits.findById(auditId).orElseThrow(() -> new BusinessException("AUDIT_NOT_FOUND",
                HttpStatus.NOT_FOUND, "Audit not found"));
    }

    static Audit.Kind nextKind(String vendorStatus) {
        if (SITE_STATUSES.contains(vendorStatus)) {
            return Audit.Kind.SITE;
        }
        return TECHNICAL_STATUSES.contains(vendorStatus) ? Audit.Kind.TECHNICAL : null;
    }

    private static BusinessException closed() {
        return new BusinessException("AUDIT_CLOSED", HttpStatus.CONFLICT, "This audit has been decided");
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value, String code) {
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException(code, HttpStatus.BAD_REQUEST, "Unknown value: " + value);
        }
    }

    static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String blankToNull(String value) {
        String cleaned = clean(value);
        return cleaned == null ? null : cleaned.toUpperCase(Locale.ROOT);
    }
}

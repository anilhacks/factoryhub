package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.Files;
import com.efactory.hub.fieldaudit.internal.FieldAuditRules.Score;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.AuditDetailView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.AuditFileView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.AuditLocationView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.AuditPhotoView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.AuditSummaryView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.AuditVendorView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.AuditorView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.CapaView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.CertificateView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.ChecklistLineView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.ChecklistScoreView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.MachineCheckView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.MeasurementView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.SampleJobView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.VendorAuditsView;
import com.efactory.hub.fieldaudit.internal.SampleJobMeasurements.Measurement;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.vendor.VendorOnboarding;
import com.efactory.hub.vendor.VendorOnboarding.VendorSnapshot;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Builds the field audit views. */
@Component
class FieldAuditPresenter {

    /** Vendor-onboarding actions shown on the validation panel. */
    static final Set<String> VALIDATION_ACTIONS = Set.of("schedule-site-visit", "reject-location",
            "approve-prequalification", "schedule-technical-audit", "reject-vendor");

    private static final List<String> SITE_DECISIONS = List.of("verify-location", "flag-location", "reject-location");
    private static final List<String> TECHNICAL_DECISIONS = List.of("approve-technical", "request-capa",
            "reject-vendor");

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
    private final VendorOnboarding vendors;
    private final UserDirectory directory;
    private final Files files;

    FieldAuditPresenter(AuditRepository audits, ChecklistItemRepository items, AuditScoreRepository scores,
            EvidencePhotoRepository photos, MachineCheckRepository machineChecks, CertificateRepository certificates,
            SampleJobRepository sampleJobs, SampleJobMeasurements measurements, CapaRepository capas,
            FieldAuditRules rules, VendorOnboarding vendors, UserDirectory directory, Files files) {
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
        this.vendors = vendors;
        this.directory = directory;
        this.files = files;
    }

    static boolean scoresEditable(Audit audit) {
        return audit.getStatus() == Audit.Status.SCHEDULED
                || (audit.getKind() == Audit.Kind.SITE && audit.getOutcome() == Audit.Outcome.VERIFIED
                        && audit.getReportFileId() == null);
    }

    AuditSummaryView summary(Audit audit) {
        VendorSnapshot vendor = vendors.vendor(audit.getVendorId());
        return summary(audit, vendor);
    }

    private AuditSummaryView summary(Audit audit, VendorSnapshot vendor) {
        return new AuditSummaryView(audit.getId(), vendor.id(), vendor.label(), vendor.companyName(),
                vendor.factoryCity(), audit.getKind().name(), audit.getStatus().name(), audit.getScheduledFor(),
                auditor(audit.getAuditorUserId()), audit.getAgenda(),
                audit.getOutcome() == null ? null : audit.getOutcome().name(), audit.getCompletedAt());
    }

    AuditDetailView detail(Audit audit) {
        VendorSnapshot vendor = vendors.vendor(audit.getVendorId());
        boolean open = audit.getStatus() == Audit.Status.SCHEDULED;
        Score score = rules.score(audit);

        List<String> missing = !open ? List.of()
                : audit.getKind() == Audit.Kind.SITE ? rules.siteMissing(audit) : rules.technicalMissing(audit);
        if (!open && audit.getKind() == Audit.Kind.SITE && audit.getOutcome() == Audit.Outcome.VERIFIED
                && audit.getReportFileId() == null) {
            missing = rules.infrastructureMissing(audit);
        }
        List<String> actions = List.of();
        if (open) {
            List<String> available = vendors.availableActions(vendor.id());
            actions = (audit.getKind() == Audit.Kind.SITE ? SITE_DECISIONS : TECHNICAL_DECISIONS).stream()
                    .filter(available::contains).toList();
        }

        Map<UUID, AuditScore> given = scores.findByAuditId(audit.getId()).stream()
                .collect(Collectors.toMap(AuditScore::getItemId, Function.identity()));
        List<ChecklistLineView> checklist = items
                .findByKindOrderBySortOrderAscNameAsc(FieldAuditRules.checklistOf(audit.getKind())).stream()
                .filter(item -> item.isActive() || given.containsKey(item.getId()))
                .map(item -> {
                    AuditScore line = given.get(item.getId());
                    return new ChecklistLineView(item.getId(), item.getCode(), item.getName(), item.getDescription(),
                            line == null ? null : line.getScore(), line == null ? null : line.getNote(),
                            line == null ? null : line.getPhotoFileId());
                })
                .toList();

        List<MachineCheckView> machines = List.of();
        List<CertificateView> certificateViews = List.of();
        SampleJobView sampleJob = null;
        CapaView capa = null;
        if (audit.getKind() == Audit.Kind.TECHNICAL) {
            Map<UUID, MachineCheck> checks = machineChecks.findByAuditIdOrderByCreatedAt(audit.getId()).stream()
                    .collect(Collectors.toMap(MachineCheck::getMachineId, Function.identity()));
            machines = vendors.machines(vendor.id()).stream().map(machine -> {
                MachineCheck check = checks.get(machine.id());
                return new MachineCheckView(machine.id(), machine.machineType(), machine.make(), machine.model(),
                        machine.quantity(), machine.precision(), machine.claimStatus(), check != null,
                        check == null ? null : check.isPresent(), check == null ? null : check.getPrecisionLimit(),
                        check == null ? null : check.getCalibrationStatus(),
                        check == null ? null : check.getCalibrationDue(), check == null ? null : check.getNote());
            }).toList();
            certificateViews = certificates.findByAuditIdOrderByCreatedAt(audit.getId()).stream()
                    .map(certificate -> new CertificateView(certificate.getId(), certificate.getKind().name(),
                            certificate.getName(), file(certificate.getFileId()), certificate.getExpiresOn()))
                    .toList();
            sampleJob = sampleJobs.findByAuditId(audit.getId()).map(this::sampleJob).orElse(null);
            capa = capas.findByAuditId(audit.getId()).map(FieldAuditPresenter::capa).orElse(null);
        }

        return new AuditDetailView(audit.getId(), audit.getKind().name(), audit.getStatus().name(),
                audit.getScheduledFor(), auditor(audit.getAuditorUserId()), audit.getAgenda(),
                new AuditVendorView(vendor.id(), vendor.label(), vendor.companyName(), vendor.legalName(),
                        vendor.factoryAddress(), vendor.factoryCity(), vendor.factoryState(), vendor.factoryPincode(),
                        vendor.factoryLocation(), vendor.status(), vendor.statusName()),
                new AuditLocationView(audit.getAddressMatchesRegistration(), audit.getAddressMatchesElectricityBill(),
                        audit.getAddressMatchesFactoryLicence(), audit.getLocationNote(), audit.getGpsLatitude(),
                        audit.getGpsLongitude(), audit.getGpsAccuracyM(), audit.getGpsCapturedAt()),
                photos.findByAuditIdOrderByTakenAt(audit.getId()).stream()
                        .map(photo -> new AuditPhotoView(photo.getId(), file(photo.getFileId()), photo.getCaption(),
                                photo.getLatitude(), photo.getLongitude(), photo.getTakenAt()))
                        .toList(),
                scoreView(score), checklist, scoresEditable(audit), machines, certificateViews, sampleJob, capa,
                audit.getSummary(), audit.getOutcome() == null ? null : audit.getOutcome().name(),
                audit.getOutcomeReason(), audit.getCompletedAt(),
                audit.getReportFileId() == null ? null : file(audit.getReportFileId()), open, missing, actions);
    }

    VendorAuditsView vendorAudits(UUID vendorId) {
        VendorSnapshot vendor = vendors.vendor(vendorId);
        List<AuditSummaryView> list = audits.findByVendorIdOrderByScheduledForDesc(vendorId).stream()
                .map(audit -> summary(audit, vendor)).toList();
        Optional<Audit> site = rules.latest(vendorId, Audit.Kind.SITE);
        ChecklistScoreView infrastructure = site.map(rules::score).map(FieldAuditPresenter::scoreView).orElse(null);
        List<String> prequalificationMissing = "LOCATION_VERIFIED".equals(vendor.status()) && site.isPresent()
                ? rules.infrastructureMissing(site.get()) : List.of();
        AuditFileView report = site.map(Audit::getReportFileId).map(this::file).orElse(null);
        CapaView openCapa = capas.findByVendorIdAndStatus(vendorId, Capa.Status.OPEN).stream().findFirst()
                .map(FieldAuditPresenter::capa).orElse(null);
        List<String> actions = vendors.availableActions(vendorId).stream()
                .filter(VALIDATION_ACTIONS::contains).toList();
        Audit.Kind next = FieldAuditService.nextKind(vendor.status());
        List<AuditorView> auditors = next == null ? List.of()
                : directory.activeStaffWithPermission(Permissions.VENDOR_AUDIT).stream()
                        .map(contact -> new AuditorView(contact.userId(), contact.displayName())).toList();
        return new VendorAuditsView(vendorId, vendor.status(), vendor.statusName(), list, auditors,
                next == null ? null : next.name(), infrastructure, prequalificationMissing, report, openCapa, actions);
    }

    static CapaView capa(Capa capa) {
        return new CapaView(capa.getId(), capa.getAuditId(), capa.getFindings(), capa.getDueOn(),
                capa.getStatus().name());
    }

    static ChecklistScoreView scoreView(Score score) {
        return new ChecklistScoreView(score.scored(), score.items(), score.total(), score.max(), score.percent(),
                score.passMarkPercent(), score.passed());
    }

    private SampleJobView sampleJob(SampleJob job) {
        List<Measurement> measured = measurements.of(job.getId());
        List<MeasurementView> views = measured.stream()
                .map(line -> new MeasurementView(line.characteristic(), line.nominal(), line.lowerTolerance(),
                        line.upperTolerance(), line.measured(), line.withinTolerance()))
                .toList();
        return new SampleJobView(job.getMode().name(), job.getDescription(),
                job.getDrawingFileId() == null ? null : file(job.getDrawingFileId()),
                job.getFaiFileId() == null ? null : file(job.getFaiFileId()), views,
                !measured.isEmpty() && measured.stream().allMatch(Measurement::withinTolerance));
    }

    private AuditorView auditor(UUID userId) {
        return new AuditorView(userId, directory.find(userId).map(UserDirectory.Contact::displayName)
                .orElse("Former user"));
    }

    AuditFileView file(UUID fileId) {
        return new AuditFileView(fileId, files.find(fileId).map(FileInfo::fileName).orElse("File"));
    }
}

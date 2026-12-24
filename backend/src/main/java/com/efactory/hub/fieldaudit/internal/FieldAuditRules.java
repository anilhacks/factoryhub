package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.fieldaudit.internal.SampleJobMeasurements.Measurement;
import com.efactory.hub.vendor.VendorOnboarding;
import com.efactory.hub.vendor.VendorOnboarding.MachineSnapshot;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** What a site visit or technical audit still lacks, and how its checklist scores (D-35). */
@Component
class FieldAuditRules {

    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final AuditRepository audits;
    private final ChecklistItemRepository items;
    private final AuditScoreRepository scores;
    private final EvidencePhotoRepository photos;
    private final MachineCheckRepository machineChecks;
    private final SampleJobRepository sampleJobs;
    private final SampleJobMeasurements measurements;
    private final VendorOnboarding vendors;
    private final FieldAuditProperties properties;

    FieldAuditRules(AuditRepository audits, ChecklistItemRepository items, AuditScoreRepository scores,
            EvidencePhotoRepository photos, MachineCheckRepository machineChecks, SampleJobRepository sampleJobs,
            SampleJobMeasurements measurements, VendorOnboarding vendors, FieldAuditProperties properties) {
        this.audits = audits;
        this.items = items;
        this.scores = scores;
        this.photos = photos;
        this.machineChecks = machineChecks;
        this.sampleJobs = sampleJobs;
        this.measurements = measurements;
        this.vendors = vendors;
        this.properties = properties;
    }

    static LocalDate today() {
        return LocalDate.now(INDIA);
    }

    static ChecklistItem.Kind checklistOf(Audit.Kind kind) {
        return kind == Audit.Kind.SITE ? ChecklistItem.Kind.INFRASTRUCTURE : ChecklistItem.Kind.QMS;
    }

    Optional<Audit> open(UUID vendorId, Audit.Kind kind) {
        return audits.findFirstByVendorIdAndKindAndStatusOrderByScheduledForDesc(vendorId, kind,
                Audit.Status.SCHEDULED);
    }

    Optional<Audit> latest(UUID vendorId, Audit.Kind kind) {
        return audits.findFirstByVendorIdAndKindOrderByScheduledForDesc(vendorId, kind);
    }

    /** The checklist score of an audit: active items only, each 0 to 5. */
    @Transactional(readOnly = true)
    Score score(Audit audit) {
        List<ChecklistItem> active = items.findByKindOrderBySortOrderAscNameAsc(checklistOf(audit.getKind()))
                .stream().filter(ChecklistItem::isActive).toList();
        Map<UUID, AuditScore> given = scores.findByAuditId(audit.getId()).stream()
                .collect(Collectors.toMap(AuditScore::getItemId, Function.identity()));
        int total = 0;
        List<String> unscored = new ArrayList<>();
        for (ChecklistItem item : active) {
            AuditScore score = given.get(item.getId());
            if (score == null) {
                unscored.add(item.getName());
            } else {
                total += score.getScore();
            }
        }
        int max = active.size() * 5;
        int percent = max == 0 ? 0 : Math.round(total * 100f / max);
        boolean passed = unscored.isEmpty() && max > 0 && percent >= properties.passMarkPercent();
        return new Score(active.size() - unscored.size(), active.size(), total, max, percent,
                properties.passMarkPercent(), passed, unscored);
    }

    /** What the site visit lacks before the location can be verified (FR-VO-05). */
    @Transactional(readOnly = true)
    List<String> siteMissing(Audit audit) {
        List<String> missing = new ArrayList<>();
        if (!audit.hasGps()) {
            missing.add("GPS location of the factory");
        }
        if (photos.findByAuditIdOrderByTakenAt(audit.getId()).isEmpty()) {
            missing.add("At least one site photo");
        }
        if (audit.getAddressMatchesRegistration() == null) {
            missing.add("Address check against the registration");
        }
        if (audit.getAddressMatchesElectricityBill() == null) {
            missing.add("Address check against the electricity bill");
        }
        if (audit.getAddressMatchesFactoryLicence() == null) {
            missing.add("Address check against the factory licence");
        }
        // D-38: a location that does not match a record cannot be verified; flag it or reject the vendor.
        if (Boolean.FALSE.equals(audit.getAddressMatchesRegistration())) {
            missing.add("Address does not match the registration: flag the location or reject instead");
        }
        if (Boolean.FALSE.equals(audit.getAddressMatchesElectricityBill())) {
            missing.add("Address does not match the electricity bill: flag the location or reject instead");
        }
        if (Boolean.FALSE.equals(audit.getAddressMatchesFactoryLicence())) {
            missing.add("Address does not match the factory licence: flag the location or reject instead");
        }
        return missing;
    }

    /** Why the infrastructure checklist does not pass yet (FR-VO-07, D-35). */
    @Transactional(readOnly = true)
    List<String> infrastructureMissing(Audit audit) {
        return checklistMissing(score(audit), "Infrastructure");
    }

    /** What the technical audit lacks before the vendor can be approved (FR-VO-09 to FR-VO-11). */
    @Transactional(readOnly = true)
    List<String> technicalMissing(Audit audit) {
        List<String> missing = new ArrayList<>();
        Set<UUID> checked = machineChecks.findByAuditIdOrderByCreatedAt(audit.getId()).stream()
                .map(MachineCheck::getMachineId).collect(Collectors.toSet());
        for (MachineSnapshot machine : vendors.machines(audit.getVendorId())) {
            if (!checked.contains(machine.id())) {
                missing.add("Machine check: " + machine.machineType() + " (" + machine.make() + ")");
            }
        }
        missing.addAll(checklistMissing(score(audit), "QMS"));
        Optional<SampleJob> sampleJob = sampleJobs.findByAuditId(audit.getId());
        if (sampleJob.isEmpty()) {
            missing.add("Sample job or FAI report");
        } else if (sampleJob.get().getMode() == SampleJob.Mode.FAI) {
            if (sampleJob.get().getFaiFileId() == null) {
                missing.add("FAI report file");
            }
        } else {
            List<Measurement> measured = measurements.of(sampleJob.get().getId());
            if (measured.isEmpty()) {
                missing.add("Sample job measurements");
            }
            measured.stream().filter(measurement -> !measurement.withinTolerance())
                    .forEach(measurement -> missing.add("Out of tolerance: " + measurement.characteristic()));
        }
        return missing;
    }

    private static List<String> checklistMissing(Score score, String name) {
        List<String> missing = new ArrayList<>();
        score.unscored().forEach(item -> missing.add(name + " score: " + item));
        if (score.max() == 0) {
            missing.add(name + " checklist has no active items");
        } else if (score.unscored().isEmpty() && !score.passed()) {
            missing.add(name + " score " + score.percent() + "% is below the pass mark of "
                    + score.passMarkPercent() + "%");
        }
        return missing;
    }

    record Score(int scored, int items, int total, int max, int percent, int passMarkPercent, boolean passed,
            List<String> unscored) {
    }
}

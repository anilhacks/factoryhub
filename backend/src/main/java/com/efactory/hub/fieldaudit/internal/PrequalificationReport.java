package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.Reports;
import com.efactory.hub.fieldaudit.internal.FieldAuditRules.Score;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.vendor.VendorOnboarding.VendorSnapshot;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The pre-qualification report (FR-VO-08, ST-10.5): factory and GPS, location checks, the infrastructure
 * checklist with its score, the auditor's summary and the site photos, rendered to PDF.
 */
@Component
class PrequalificationReport {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.ENGLISH)
            .withZone(FieldAuditRules.INDIA);

    private final ChecklistItemRepository items;
    private final AuditScoreRepository scores;
    private final EvidencePhotoRepository photos;
    private final FieldAuditRules rules;
    private final UserDirectory directory;
    private final Reports reports;

    PrequalificationReport(ChecklistItemRepository items, AuditScoreRepository scores, EvidencePhotoRepository photos,
            FieldAuditRules rules, UserDirectory directory, Reports reports) {
        this.items = items;
        this.scores = scores;
        this.photos = photos;
        this.rules = rules;
        this.directory = directory;
        this.reports = reports;
    }

    FileInfo render(Audit site, VendorSnapshot vendor) {
        String text = text(site, vendor);
        String footer = "factoryHub · Confidential · Pre-qualification report " + vendor.label();
        return reports.render(text, footer, FilePurpose.AUDIT_REPORT, null,
                "Pre-qualification report " + vendor.label() + ".pdf");
    }

    String text(Audit site, VendorSnapshot vendor) {
        StringBuilder out = new StringBuilder();
        line(out, "# Pre-qualification report");
        line(out, vendor.companyName() + (vendor.legalName() == null || vendor.legalName().equals(vendor.companyName())
                ? "" : " (" + vendor.legalName() + ")") + " · " + vendor.label());
        line(out, "Site visit " + STAMP.format(site.getScheduledFor()) + " by " + name(site.getAuditorUserId()));
        line(out, "");

        line(out, "## Factory");
        line(out, "- Address: " + join(vendor.factoryAddress(), vendor.factoryCity(), vendor.factoryState(),
                vendor.factoryPincode()));
        line(out, "- GSTIN: " + orDash(vendor.gstin()) + "   PAN: " + orDash(vendor.pan()));
        if (site.hasGps()) {
            line(out, "- GPS: " + plain(site.getGpsLatitude()) + ", " + plain(site.getGpsLongitude())
                    + (site.getGpsAccuracyM() == null ? "" : " (within " + plain(site.getGpsAccuracyM()) + " m)")
                    + (site.getGpsCapturedAt() == null ? "" : ", captured " + STAMP.format(site.getGpsCapturedAt())));
        }
        line(out, "");

        line(out, "## Location checks");
        line(out, "- Address on registration: " + match(site.getAddressMatchesRegistration()));
        line(out, "- Address on electricity bill: " + match(site.getAddressMatchesElectricityBill()));
        line(out, "- Address on factory licence: " + match(site.getAddressMatchesFactoryLicence()));
        if (site.getLocationNote() != null) {
            line(out, site.getLocationNote());
        }
        line(out, "");

        Score score = rules.score(site);
        line(out, "## Infrastructure checklist");
        Map<UUID, AuditScore> given = scores.findByAuditId(site.getId()).stream()
                .collect(Collectors.toMap(AuditScore::getItemId, Function.identity()));
        for (ChecklistItem item : items.findByKindOrderBySortOrderAscNameAsc(ChecklistItem.Kind.INFRASTRUCTURE)) {
            AuditScore line = given.get(item.getId());
            if (line == null && !item.isActive()) {
                continue;
            }
            line(out, "- " + item.getName() + ": " + (line == null ? "not scored" : line.getScore() + " / 5")
                    + (line == null || line.getNote() == null ? "" : " — " + line.getNote()));
        }
        line(out, "Total " + score.total() + " of " + score.max() + " (" + score.percent() + "%); pass mark "
                + score.passMarkPercent() + "%: " + (score.passed() ? "passed" : "not passed"));
        line(out, "");

        if (site.getSummary() != null) {
            line(out, "## Auditor's summary");
            line(out, site.getSummary());
            line(out, "");
        }

        List<EvidencePhoto> evidence = photos.findByAuditIdOrderByTakenAt(site.getId());
        if (!evidence.isEmpty()) {
            line(out, "## Site photos");
            for (EvidencePhoto photo : evidence) {
                line(out, "!image:" + photo.getFileId() + " " + (photo.getCaption() == null ? "" : photo.getCaption()
                        + " · ") + STAMP.format(photo.getTakenAt())
                        + (photo.getLatitude() == null ? "" : " · " + plain(photo.getLatitude()) + ", "
                                + plain(photo.getLongitude())));
            }
            line(out, "");
        }

        line(out, "## Decision");
        line(out, "Pre-qualified by " + Caller.userId().map(this::name).orElse("factoryHub") + " on "
                + FieldAuditService.DATE.format(FieldAuditRules.today()) + ".");
        return out.toString();
    }

    private String name(UUID userId) {
        return directory.find(userId).map(UserDirectory.Contact::displayName).orElse("factoryHub staff");
    }

    private static String plain(java.math.BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static String match(Boolean value) {
        return value == null ? "not checked" : value ? "matches" : "does not match";
    }

    private static String join(String... parts) {
        return java.util.Arrays.stream(parts).filter(part -> part != null && !part.isBlank())
                .collect(Collectors.joining(", "));
    }

    private static String orDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private static void line(StringBuilder out, String text) {
        out.append(text).append('\n');
    }
}

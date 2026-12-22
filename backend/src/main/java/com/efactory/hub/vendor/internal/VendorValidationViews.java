package com.efactory.hub.vendor.internal;

import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.Files;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.workflow.WorkflowEngine;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What the commercials, agreements and activation screens show, for Vendor Management and for the vendor. */
@Component
class VendorValidationViews {

    static final Set<VendorStatus> SIGNING_OPEN = EnumSet.of(VendorStatus.AGREEMENT_ON_HOLD,
            VendorStatus.AGREEMENTS_SIGNED, VendorStatus.ACTIVE, VendorStatus.PILOT_ORDER,
            VendorStatus.APPROVED_ACTIVE_VENDOR);
    private static final Set<VendorStatus> RENEWABLE = EnumSet.of(VendorStatus.ACTIVE, VendorStatus.PILOT_ORDER,
            VendorStatus.APPROVED_ACTIVE_VENDOR, VendorStatus.AGREEMENTS_SIGNED);
    private static final List<String> STEPS = List.of("Application", "Desk screening", "Site visit",
            "Technical audit", "Commercials", "Agreements", "Portal active");

    private final VendorValidationRules rules;
    private final VendorAgreementRepository agreements;
    private final RateCardRepository rateCards;
    private final RateCardLines lines;
    private final MachineRepository machines;
    private final Files files;
    private final WorkflowEngine workflow;

    VendorValidationViews(VendorValidationRules rules, VendorAgreementRepository agreements,
            RateCardRepository rateCards, RateCardLines lines, MachineRepository machines, Files files,
            WorkflowEngine workflow) {
        this.rules = rules;
        this.agreements = agreements;
        this.rateCards = rateCards;
        this.lines = lines;
        this.machines = machines;
        this.files = files;
        this.workflow = workflow;
    }

    /** Vendor Management's view: rate card and benchmark (vendor:rates only), agreements, activation. */
    CommercialsView commercials(Vendor vendor) {
        UUID id = vendor.getId();
        boolean canManage = Caller.isStaff() && Caller.hasPermission(Permissions.VENDOR_MANAGE);
        boolean seeRates = Caller.isStaff() && Caller.hasPermission(Permissions.VENDOR_RATES);
        RateCardView rateCard = null;
        List<BenchmarkView> benchmark = List.of();
        if (seeRates) {
            RateCard card = rateCards.findByVendorId(id).orElse(null);
            if (card != null) {
                List<RateLine> rateLines = lines.of(card.getId()).stream()
                        .map(line -> new RateLine(line.machineType(), line.hourlyRate())).toList();
                rateCard = new RateCardView(rateLines, card.getMaterialHandlingCost(), card.getMaterialHandlingNote(),
                        card.getCapacityHoursPerMonth(), card.getCapacityNote(), card.getPaymentTermsDays(),
                        card.getPaymentTermsNote(), card.getNotes(), card.getUpdatedAt());
            }
            benchmark = benchmark(vendor, rateCard);
        }
        boolean editableRates = canManage && seeRates && (vendor.getStatus() == VendorStatus.TECHNICALLY_APPROVED
                || vendor.getStatus() == VendorStatus.COMMERCIALS_AGREED
                || vendor.getStatus() == VendorStatus.AGREEMENT_ON_HOLD);
        List<VerifiedMachine> verified = machines.findByVendorIdOrderByCreatedAt(id).stream()
                .filter(Machine::isAuditVerified)
                .map(machine -> new VerifiedMachine(machine.getId(), machine.getMachineType(), machine.getMake(),
                        machine.getModel(), machine.getQuantity(), machine.getVerifiedPrecision(),
                        machine.getCalibrationStatus(), machine.getCalibrationDue()))
                .toList();
        boolean beforeActive = !VendorGates.APPROVED_FOR_JOBS.contains(vendor.getStatus());
        return new CommercialsView(id, vendor.getStatus().name(),
                workflow.statusName(VendorApplicationService.WORKFLOW, vendor.getStatus().name()),
                vendor.getVendorNumber(), vendor.getActivatedAt(), isPilot(vendor), seeRates, canManage, editableRates,
                rateCard, benchmark, rules.rateCardMissing(id), agreements(vendor, false, canManage),
                beforeActive ? rules.activationMissing(id) : List.of(), verified, steps(vendor.getStatus()));
    }

    /** The vendor's own view (ST-12.2, ST-12.5): progress and its agreements; never rates or benchmarks. */
    MyOnboardingView mine(Vendor vendor) {
        boolean editor = vendor.getId().equals(Caller.tenantOf(Audience.VENDOR))
                && Caller.hasPermission(Permissions.COMPANY_EDIT);
        return new MyOnboardingView(vendor.getId(), vendor.getStatus().name(),
                workflow.statusName(VendorApplicationService.WORKFLOW, vendor.getStatus().name()),
                vendor.getVendorNumber(), vendor.getActivatedAt(), isPilot(vendor), steps(vendor.getStatus()),
                agreements(vendor, editor, false));
    }

    static boolean isPilot(Vendor vendor) {
        return vendor.getStatus() == VendorStatus.ACTIVE || vendor.getStatus() == VendorStatus.PILOT_ORDER;
    }

    private List<VendorAgreementView> agreements(Vendor vendor, boolean vendorEditor, boolean manager) {
        UUID id = vendor.getId();
        Map<VendorAgreement.Kind, VendorAgreement> current = rules.current(id);
        Map<VendorAgreement.Kind, VendorAgreement> inForce = rules.inForce(id);
        boolean signingOpen = SIGNING_OPEN.contains(vendor.getStatus());
        boolean renewable = RENEWABLE.contains(vendor.getStatus());
        return agreements.findByVendorIdOrderByKindAscRevisionDesc(id).stream()
                .map(agreement -> {
                    boolean isCurrent = current.get(agreement.getKind()) == agreement;
                    boolean isInForce = inForce.get(agreement.getKind()) == agreement;
                    return new VendorAgreementView(agreement.getId(), agreement.getKind(), agreement.getKind().title(),
                            agreement.getRevision(), agreement.getStatus(), agreement.getTemplateVersion(),
                            agreement.getGeneratedFileId(), fileName(agreement.getGeneratedFileId()),
                            agreement.getSignedFileId(), fileName(agreement.getSignedFileId()),
                            agreement.getSignedUploadedAt(), agreement.getRejectionReason(),
                            agreement.getValidFrom(), agreement.getValidUntil(), isCurrent, isInForce,
                            vendorEditor && signingOpen && isCurrent && agreement.awaitingSignedCopy(),
                            manager && agreement.getStatus() == VendorAgreement.Status.SIGNED,
                            manager && renewable && isCurrent && (agreement.getStatus() == VendorAgreement.Status.VERIFIED
                                    || agreement.getStatus() == VendorAgreement.Status.EXPIRED));
                })
                .toList();
    }

    private List<BenchmarkView> benchmark(Vendor vendor, RateCardView card) {
        List<String> types = new ArrayList<>();
        if (card != null) {
            card.rates().forEach(line -> types.add(line.machineType()));
        }
        machines.findByVendorIdOrderByCreatedAt(vendor.getId()).forEach(machine -> {
            if (types.stream().noneMatch(type -> type.equalsIgnoreCase(machine.getMachineType()))) {
                types.add(machine.getMachineType());
            }
        });
        return types.stream().map(type -> {
            RateCardLines.Benchmark found = lines.benchmark(vendor.getId(), vendor.getTierId(), type);
            BigDecimal own = card == null ? null : card.rates().stream()
                    .filter(line -> line.machineType().equalsIgnoreCase(type)).map(RateLine::hourlyRate)
                    .findFirst().orElse(null);
            return new BenchmarkView(type, own, found.vendors(), found.min(), found.median(), found.max());
        }).toList();
    }

    /** Onboarding progress in the vendor's words (requirements 5.2, 5.3). */
    static List<OnboardingStep> steps(VendorStatus status) {
        int current = switch (status) {
            case APPLIED, DOCUMENTS_INCOMPLETE -> 0;
            case DESK_SCREENED, SITE_VISIT_SCHEDULED, LOCATION_FLAGGED -> 2;
            case LOCATION_VERIFIED, PRE_QUALIFIED, TECHNICAL_AUDIT, CAPA_REQUESTED -> 3;
            case TECHNICALLY_APPROVED -> 4;
            case COMMERCIALS_AGREED, AGREEMENT_ON_HOLD -> 5;
            case AGREEMENTS_SIGNED -> 6;
            case ACTIVE, PILOT_ORDER, APPROVED_ACTIVE_VENDOR -> 7;
            case REJECTED, SUSPENDED, BLACKLISTED -> -1;
        };
        List<OnboardingStep> steps = new ArrayList<>();
        for (int index = 0; index < STEPS.size(); index++) {
            String state = current < 0 ? "TODO" : index < current ? "DONE" : index == current ? "CURRENT" : "TODO";
            steps.add(new OnboardingStep(index, STEPS.get(index), state));
        }
        return steps;
    }

    private String fileName(UUID fileId) {
        return fileId == null ? null : files.find(fileId).map(FileInfo::fileName).orElse(null);
    }

    // ---- Views ----------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"vendorId", "status", "statusName", "pilot", "canSeeRates", "canManage",
            "ratesEditable", "benchmark", "rateCardMissing", "agreements", "activationMissing", "verifiedMachines",
            "steps"})
    record CommercialsView(UUID vendorId, String status, String statusName, String vendorNumber, Instant activatedAt,
            boolean pilot, boolean canSeeRates, boolean canManage, boolean ratesEditable, RateCardView rateCard,
            List<BenchmarkView> benchmark, List<String> rateCardMissing, List<VendorAgreementView> agreements,
            List<String> activationMissing, List<VerifiedMachine> verifiedMachines, List<OnboardingStep> steps) {
    }

    @Schema(requiredProperties = {"vendorId", "status", "statusName", "pilot", "steps", "agreements"})
    record MyOnboardingView(UUID vendorId, String status, String statusName, String vendorNumber,
            Instant activatedAt, boolean pilot, List<OnboardingStep> steps, List<VendorAgreementView> agreements) {
    }

    @Schema(requiredProperties = {"index", "name", "state"})
    record OnboardingStep(int index, String name, String state) {
    }

    @Schema(requiredProperties = {"rates"})
    record RateCardView(List<RateLine> rates, BigDecimal materialHandlingCost, String materialHandlingNote,
            Integer capacityHoursPerMonth, String capacityNote, Integer paymentTermsDays, String paymentTermsNote,
            String notes, Instant updatedAt) {
    }

    @Schema(requiredProperties = {"machineType", "hourlyRate"})
    record RateLine(String machineType, BigDecimal hourlyRate) {
    }

    @Schema(requiredProperties = {"machineType", "vendors"})
    record BenchmarkView(String machineType, BigDecimal ownRate, int vendors, BigDecimal min, BigDecimal median,
            BigDecimal max) {
    }

    @Schema(requiredProperties = {"id", "machineType", "make", "quantity"})
    record VerifiedMachine(UUID id, String machineType, String make, String model, int quantity, String precision,
            String calibrationStatus, LocalDate calibrationDue) {
    }

    @Schema(requiredProperties = {"id", "kind", "title", "revision", "status", "templateVersion", "generatedFileId",
            "current", "inForce", "canUploadSignedCopy", "canDecide", "canRenew"})
    record VendorAgreementView(UUID id, VendorAgreement.Kind kind, String title, int revision, VendorAgreement.Status status,
            int templateVersion, UUID generatedFileId, String generatedFileName, UUID signedFileId,
            String signedFileName, Instant signedUploadedAt, String rejectionReason, LocalDate validFrom,
            LocalDate validUntil, boolean current, boolean inForce, boolean canUploadSignedCopy, boolean canDecide,
            boolean canRenew) {
    }
}

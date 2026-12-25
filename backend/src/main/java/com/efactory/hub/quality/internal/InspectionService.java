package com.efactory.hub.quality.internal;

import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory.Contact;
import com.efactory.hub.order.VendorPurchaseOrders.OrderInfo;
import com.efactory.hub.order.VendorPurchaseOrders.PurchaseOrder;
import com.efactory.hub.quality.internal.QualityViews.InspectionRow;
import com.efactory.hub.quality.internal.QualityViews.Inspector;
import com.efactory.hub.quality.internal.QualityViews.CtqResultInput;
import com.efactory.hub.quality.internal.QualityViews.OpenInspectionInput;
import com.efactory.hub.quality.internal.QualityViews.ResultInput;
import com.efactory.hub.quality.internal.QualityViews.ScheduleInput;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.numbering.BusinessNumbers;
import com.efactory.hub.shared.numbering.NumberType;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Hold-point inspections and NCRs (ST-22.3 to ST-22.5, D-64, D-65). Quality schedules each requested inspection,
 * at the eFactory Hub by default and at the production site only with a reason (FR-CF-04), records a result per
 * CTQ parameter (the result follows from the measurements), and decides the NCR a failed inspection opens.
 */
@Service
class InspectionService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final QualityService quality;
    private final InspectionRepository inspections;
    private final InspectionMeasurementRepository measurements;
    private final InspectionFileRepository evidence;
    private final NcrRepository ncrs;
    private final BusinessNumbers numbers;
    private final AuditTrail audit;

    InspectionService(QualityService quality, InspectionRepository inspections,
            InspectionMeasurementRepository measurements, InspectionFileRepository evidence, NcrRepository ncrs,
            BusinessNumbers numbers, AuditTrail audit) {
        this.quality = quality;
        this.inspections = inspections;
        this.measurements = measurements;
        this.evidence = evidence;
        this.ncrs = ncrs;
        this.numbers = numbers;
        this.audit = audit;
    }

    /**
     * The Quality queue: inspections requested or scheduled, and failed inspections whose NCR waits for a decision
     * (Quality's disposition or the client's concession), oldest first; or every inspection with all.
     */
    @Transactional(readOnly = true)
    public List<InspectionRow> queue(boolean all) {
        QualityService.requireStaff(Permissions.ORDER_VIEW);
        Map<UUID, Ncr> undecided = new HashMap<>();
        ncrs.findByStatusIn(List.of(Ncr.Status.OPEN, Ncr.Status.AWAITING_CLIENT))
                .forEach(ncr -> undecided.put(ncr.getInspectionId(), ncr));
        List<Inspection> found;
        if (all) {
            found = inspections.findAll().stream().sorted((a, b) -> b.getCreatedAt().compareTo(a.getCreatedAt()))
                    .toList();
        } else {
            List<Inspection> waiting = new java.util.ArrayList<>(inspections.findByStatusInOrderByCreatedAt(
                    List.of(Inspection.Status.REQUESTED, Inspection.Status.SCHEDULED)));
            inspections.findAllById(undecided.keySet()).forEach(waiting::add);
            waiting.sort((a, b) -> a.getCreatedAt().compareTo(b.getCreatedAt()));
            found = waiting;
        }
        Map<UUID, String> vendorNames = new HashMap<>();
        Map<UUID, String> orderNumbers = new HashMap<>();
        return found.stream().map(inspection -> {
            PurchaseOrder po = quality.po(inspection.getVendorPoId()).orElse(null);
            Ncr ncr = undecided.get(inspection.getId());
            String vendorName = po == null ? "Vendor" : vendorNames.computeIfAbsent(po.vendorId(), quality::vendorName);
            String orderNumber = orderNumbers.computeIfAbsent(inspection.getOrderId(),
                    id -> quality.order(id).orderNumber());
            return new InspectionRow(inspection.getId(), inspection.getOrderId(), orderNumber,
                    po == null ? null : po.poNumber(), vendorName, inspection.getHoldPoint(),
                    inspection.getHoldPoint().label(), inspection.getAttempt(), inspection.getStatus().name(),
                    inspection.getLocation(), inspection.getScheduledOn(), quality.userName(inspection.getInspectorId()),
                    ncr == null ? null : ncr.getNcrNumber(), ncr == null ? null : ncr.getStatus().name());
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<Inspector> inspectors() {
        QualityService.requireStaff(Permissions.QUALITY_MANAGE);
        return quality.inspectors().stream().map(contact -> new Inspector(contact.userId(), contact.displayName()))
                .toList();
    }

    /** Quality sets where, when and by whom (ST-22.3); the production site needs a reason (FR-CF-04). */
    @Transactional
    public UUID schedule(UUID inspectionId, ScheduleInput input) {
        QualityService.requireStaff(Permissions.QUALITY_MANAGE);
        Inspection inspection = find(inspectionId);
        if (!inspection.isOpen()) {
            throw new BusinessException("INSPECTION_DONE", HttpStatus.CONFLICT, "This inspection has a result");
        }
        String reason = QualityService.clean(input.locationReason());
        String tpia = QualityService.clean(input.tpiaName());
        if (input.location() == Location.PRODUCTION_SITE && reason == null) {
            throw QualityService.invalid("LOCATION_REASON_REQUIRED", "Inspection at the production site needs a "
                    + "reason: hold points are inspected at the eFactory Hub by default (FR-CF-04)");
        }
        if (input.location() == Location.TPIA && tpia == null) {
            throw QualityService.invalid("TPIA_NAME_REQUIRED", "Name the third-party inspection agency");
        }
        if (input.scheduledOn().isBefore(LocalDate.now(INDIA))) {
            throw QualityService.invalid("DATE_IN_PAST", "Schedule the inspection for today or later");
        }
        Contact inspector = quality.inspectors().stream().filter(c -> c.userId().equals(input.inspectorId()))
                .findFirst().orElseThrow(() -> QualityService.invalid("NOT_AN_INSPECTOR",
                        "Choose an active factoryHub user with the Quality role"));
        Map<String, Object> before = inspection.auditView();
        inspection.schedule(input.location(), input.location() == Location.PRODUCTION_SITE ? reason : null,
                input.location() == Location.TPIA ? tpia : null, input.scheduledOn(), inspector.userId());
        inspections.save(inspection);
        PurchaseOrder po = quality.po(inspection.getVendorPoId()).orElseThrow();
        audit.record("INSPECTION_SCHEDULED", "inspection", inspection.getId(), po.vendorId(), before,
                inspection.auditView());
        String where = QualityService.locationName(inspection.getLocation(), inspection.getTpiaName());
        quality.tellVendor(po.vendorId(), inspection.getHoldPoint().label() + " inspection of " + po.poNumber()
                        + " on " + inspection.getScheduledOn(),
                "factoryHub Quality will inspect purchase order " + po.poNumber() + " (Ref No. " + po.refNo()
                        + ") at the " + inspection.getHoldPoint().label().toLowerCase() + " hold point on "
                        + inspection.getScheduledOn() + ", at the " + where + "."
                        + (inspection.getLocation() == Location.HUB
                        ? " Please bring the parts with their records to the eFactory Hub." : "")
                        + "\n\nSign in to factoryHub and open the purchase order to see the CTQ parameters.");
        return inspection.getOrderId();
    }

    /**
     * The inspector records a result per CTQ parameter of the hold point (ST-22.4). A value outside the limits, or
     * a parameter judged not conforming, fails the inspection and opens an NCR (ST-22.5).
     */
    @Transactional
    public UUID recordResults(UUID inspectionId, ResultInput input) {
        QualityService.requireStaff(Permissions.QUALITY_MANAGE);
        Inspection inspection = find(inspectionId);
        if (inspection.getStatus() != Inspection.Status.SCHEDULED) {
            throw new BusinessException(inspection.isOpen() ? "INSPECTION_NOT_SCHEDULED" : "INSPECTION_DONE",
                    HttpStatus.CONFLICT, inspection.isOpen() ? "Schedule the inspection before recording results"
                    : "This inspection already has a result");
        }
        Qap qap = quality.qap(inspection.getOrderId()).filter(found -> found.getStatus() == Qap.Status.APPROVED)
                .orElseThrow(() -> new BusinessException("QAP_NOT_APPROVED", HttpStatus.CONFLICT,
                        "Results are recorded against the approved QAP; the current revision is not approved"));
        Map<UUID, CtqParameter> expected = quality.ctqsAt(qap, inspection.getHoldPoint()).stream()
                .collect(Collectors.toMap(CtqParameter::getId, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        Map<UUID, CtqResultInput> given = new LinkedHashMap<>();
        for (CtqResultInput measurement : input.measurements()) {
            if (!expected.containsKey(measurement.ctqParameterId())) {
                throw QualityService.invalid("UNKNOWN_CTQ", "A result is for a parameter this hold point does not "
                        + "check");
            }
            if (given.put(measurement.ctqParameterId(), measurement) != null) {
                throw QualityService.invalid("CTQ_TWICE", "Give one result per parameter");
            }
        }
        List<String> failures = new ArrayList<>();
        List<InspectionMeasurement> rows = new ArrayList<>();
        for (CtqParameter ctq : expected.values()) {
            CtqResultInput measurement = given.get(ctq.getId());
            if (measurement == null) {
                throw QualityService.invalid("CTQ_MISSING", "Record a result for \"" + ctq.getName() + "\"");
            }
            boolean conforming;
            BigDecimal value = measurement.value();
            if (ctq.measured()) {
                if (value == null) {
                    throw QualityService.invalid("VALUE_REQUIRED", "Enter the measured value of \"" + ctq.getName()
                            + "\"");
                }
                conforming = ctq.within(value);
            } else {
                if (measurement.conforming() == null) {
                    throw QualityService.invalid("CONFORMITY_REQUIRED", "Say whether \"" + ctq.getName()
                            + "\" conforms");
                }
                conforming = measurement.conforming();
            }
            if (!conforming) {
                failures.add(describe(ctq, value));
            }
            rows.add(new InspectionMeasurement(inspection, ctq, value, conforming,
                    QualityService.clean(measurement.note())));
        }
        Set<UUID> fileIds = new LinkedHashSet<>(input.fileIds() == null ? List.of() : input.fileIds());
        for (UUID fileId : fileIds) {
            quality.requireFile(fileId, FilePurpose.INSPECTION_EVIDENCE, null);
        }
        Map<String, Object> before = inspection.auditView();
        boolean passed = failures.isEmpty();
        String note = QualityService.clean(input.note());
        inspection.result(passed, note, Caller.requireUserId());
        inspections.save(inspection);
        measurements.saveAll(rows);
        fileIds.forEach(fileId -> evidence.save(new InspectionFile(inspection, fileId)));
        PurchaseOrder po = quality.po(inspection.getVendorPoId()).orElseThrow();
        Map<String, Object> after = inspection.auditView();
        after.put("measurements", rows.stream().map(InspectionMeasurement::auditView).toList());
        after.put("evidence", List.copyOf(fileIds));
        audit.record(passed ? "INSPECTION_PASSED" : "INSPECTION_FAILED", "inspection", inspection.getId(),
                po.vendorId(), before, after);

        // A re-inspection closes the NCR that asked for it.
        ncrs.findByReinspectionId(inspection.getId()).ifPresent(previous -> {
            Map<String, Object> ncrBefore = previous.auditView();
            previous.close(passed ? "Re-inspection passed" : "Re-inspection failed");
            ncrs.save(previous);
            audit.record("NCR_CLOSED", "ncr", previous.getId(), po.vendorId(), ncrBefore, previous.auditView());
        });

        String label = inspection.getHoldPoint().label();
        if (passed) {
            quality.tellVendor(po.vendorId(), label + " inspection of " + po.poNumber() + " passed",
                    "The " + label.toLowerCase() + " inspection of purchase order " + po.poNumber() + " (Ref No. "
                            + po.refNo() + ") passed. You can report the next production stage.");
        } else {
            String description = String.join("; ", failures) + (note == null ? "" : ". " + note);
            Ncr ncr = ncrs.save(new Ncr(numbers.next(NumberType.NCR), inspection, description));
            audit.record("NCR_OPENED", "ncr", ncr.getId(), po.vendorId(), null, ncr.auditView());
            quality.tellVendor(po.vendorId(), label + " inspection of " + po.poNumber() + " failed: "
                            + ncr.getNcrNumber(),
                    "The " + label.toLowerCase() + " inspection of purchase order " + po.poNumber() + " (Ref No. "
                            + po.refNo() + ") failed:\n\n" + description + "\n\nfactoryHub Quality will tell you how "
                            + "to proceed under " + ncr.getNcrNumber() + ". Please do not go on with the next stage.");
            quality.tellQuality(ncr.getNcrNumber() + " opened on " + po.poNumber(), label + " inspection of "
                    + po.poNumber() + " failed: " + description + "\n\nDecide the disposition in the order's "
                    + "Quality section.");
        }
        return inspection.getOrderId();
    }

    /**
     * Quality decides a failed inspection's NCR (ST-22.5): rework or reject opens a re-inspection; use as is goes
     * to the client for a concession (D-65), and not again once the client refused it.
     */
    @Transactional
    public UUID dispose(UUID ncrId, Ncr.Disposition disposition, String reason) {
        QualityService.requireStaff(Permissions.QUALITY_MANAGE);
        Ncr ncr = ncrs.findById(ncrId).orElseThrow(() -> new BusinessException("NCR_NOT_FOUND", HttpStatus.NOT_FOUND,
                "NCR not found"));
        if (ncr.getStatus() != Ncr.Status.OPEN) {
            throw new BusinessException("NCR_NOT_OPEN", HttpStatus.CONFLICT, "This NCR is already decided");
        }
        if (disposition == Ncr.Disposition.USE_AS_IS && ncr.getClientDecision() == Ncr.ClientDecision.REFUSED) {
            throw new BusinessException("CONCESSION_REFUSED", HttpStatus.CONFLICT,
                    "The client refused to accept these parts as they are: choose rework or reject");
        }
        OrderInfo order = quality.order(ncr.getOrderId());
        PurchaseOrder po = quality.po(ncr.getVendorPoId()).orElseThrow();
        Map<String, Object> before = ncr.auditView();
        UUID reinspectionId = null;
        if (disposition != Ncr.Disposition.USE_AS_IS) {
            Inspection failed = find(ncr.getInspectionId());
            Qap qap = quality.qap(ncr.getOrderId()).orElseThrow(QualityService::qapNotFound);
            QapHoldPoint point = quality.holdPoint(qap, ncr.getHoldPoint()).orElseThrow(() ->
                    new BusinessException("HOLD_POINT_REMOVED", HttpStatus.CONFLICT,
                            "The QAP no longer has this hold point"));
            reinspectionId = quality.openInspection(ncr.getOrderId(), ncr.getVendorPoId(), point,
                    failed.getAttempt() + 1).getId();
        }
        String why = reason.trim();
        ncr.dispose(disposition, why, Caller.requireUserId(), reinspectionId);
        ncrs.save(ncr);
        audit.record("NCR_DISPOSITION", "ncr", ncr.getId(), po.vendorId(), before, ncr.auditView());
        String what = switch (disposition) {
            case REWORK -> "Rework the parts; factoryHub Quality will inspect them again.";
            case REJECT -> "The parts are rejected: make replacements; factoryHub Quality will inspect them.";
            case USE_AS_IS -> "factoryHub is asking the client to accept the parts as they are; wait for the answer.";
        };
        quality.tellVendor(po.vendorId(), ncr.getNcrNumber() + " on " + po.poNumber() + ": " + label(disposition),
                ncr.getNcrNumber() + " (" + ncr.getDescription() + ")\n\n" + what + "\n\nReason: " + why);
        if (disposition == Ncr.Disposition.USE_AS_IS) {
            quality.tellClient(order, "Concession requested on order " + order.orderNumber(),
                    "A " + ncr.getHoldPoint().label().toLowerCase() + " inspection on order " + order.orderNumber()
                            + " found: " + ncr.getDescription() + "\n\nfactoryHub Quality proposes to accept the parts "
                            + "as they are: " + why + "\n\nSign in to factoryHub and open the order to accept or "
                            + "refuse.");
        }
        return ncr.getOrderId();
    }

    /** The client accepts the parts as they are, or refuses (ST-22.5, D-65). */
    @Transactional
    public void decideConcession(UUID orderId, UUID ncrId, boolean accepted, String comment) {
        OrderInfo order = quality.clientOrder(orderId);
        Caller.requirePermission(Permissions.QUALITY_APPROVE);
        Ncr ncr = ncrs.findById(ncrId).filter(found -> found.getOrderId().equals(order.id()))
                .filter(found -> found.getDisposition() == Ncr.Disposition.USE_AS_IS)
                .orElseThrow(() -> new BusinessException("NCR_NOT_FOUND", HttpStatus.NOT_FOUND, "Concession not found"));
        if (ncr.getStatus() != Ncr.Status.AWAITING_CLIENT) {
            throw new BusinessException("CONCESSION_DECIDED", HttpStatus.CONFLICT, "This concession is decided");
        }
        PurchaseOrder po = quality.po(ncr.getVendorPoId()).orElseThrow();
        Map<String, Object> before = ncr.auditView();
        ncr.clientDecides(accepted, QualityService.clean(comment), Caller.requireUserId());
        ncrs.save(ncr);
        audit.record(accepted ? "NCR_CONCESSION_ACCEPTED" : "NCR_CONCESSION_REFUSED", "ncr", ncr.getId(),
                order.customerId(), before, ncr.auditView());
        quality.tellQuality(ncr.getNcrNumber() + (accepted ? ": concession accepted" : ": concession refused"),
                "The client " + (accepted ? "accepted" : "refused") + " the parts of " + po.poNumber() + " as they are"
                        + (comment == null || comment.isBlank() ? "." : ":\n\n" + comment.trim())
                        + (accepted ? "" : "\n\nChoose rework or reject in the order's Quality section."));
        if (accepted) {
            quality.tellVendor(po.vendorId(), ncr.getNcrNumber() + " closed",
                    ncr.getNcrNumber() + " on purchase order " + po.poNumber() + " is closed: the parts are accepted "
                            + "as they are. You can report the next production stage.");
        }
    }

    /**
     * Quality opens an inspection by hand, for a hold point of the approved QAP that has none on the PO (one added
     * in a later revision, or a stage Operations corrected past).
     */
    @Transactional
    public UUID open(UUID orderId, OpenInspectionInput input) {
        QualityService.requireStaff(Permissions.QUALITY_MANAGE);
        quality.openOrder(orderId);
        PurchaseOrder po = quality.po(input.vendorPoId()).filter(found -> found.orderId().equals(orderId))
                .filter(found -> !found.cancelled())
                .orElseThrow(() -> new BusinessException("PO_NOT_FOUND", HttpStatus.NOT_FOUND,
                        "Purchase order not found"));
        Qap qap = quality.qap(orderId).filter(found -> found.getStatus() == Qap.Status.APPROVED)
                .orElseThrow(() -> new BusinessException("QAP_NOT_APPROVED", HttpStatus.CONFLICT,
                        "The client has not approved the QAP"));
        QapHoldPoint point = quality.holdPoint(qap, input.holdPoint()).orElseThrow(() ->
                QualityService.invalid("NOT_IN_QAP", "The QAP does not have this hold point"));
        if (!inspections.findByVendorPoIdAndHoldPointOrderByAttemptDesc(po.id(), input.holdPoint()).isEmpty()) {
            throw new BusinessException("INSPECTION_EXISTS", HttpStatus.CONFLICT,
                    "This hold point already has an inspection on the PO");
        }
        quality.openInspection(orderId, po.id(), point, 1);
        return orderId;
    }

    private Inspection find(UUID inspectionId) {
        return inspections.findById(inspectionId).orElseThrow(() -> new BusinessException("INSPECTION_NOT_FOUND",
                HttpStatus.NOT_FOUND, "Inspection not found"));
    }

    private static String describe(CtqParameter ctq, BigDecimal value) {
        if (value == null) {
            return ctq.getName() + " not conforming";
        }
        String unit = ctq.getUnit() == null ? "" : " " + ctq.getUnit();
        String limits = (ctq.getLowerLimit() == null ? "" : "min " + ctq.getLowerLimit().stripTrailingZeros()
                .toPlainString()) + (ctq.getLowerLimit() != null && ctq.getUpperLimit() != null ? ", " : "")
                + (ctq.getUpperLimit() == null ? "" : "max " + ctq.getUpperLimit().stripTrailingZeros().toPlainString());
        return ctq.getName() + " " + value.stripTrailingZeros().toPlainString() + unit + " (" + limits + unit + ")";
    }

    private static String label(Ncr.Disposition disposition) {
        return switch (disposition) {
            case REWORK -> "rework";
            case REJECT -> "rejected";
            case USE_AS_IS -> "use as is, subject to the client";
        };
    }
}

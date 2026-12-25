package com.efactory.hub.quality.internal;

import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.Files;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.iam.UserDirectory.Contact;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.order.VendorPurchaseOrders;
import com.efactory.hub.order.VendorPurchaseOrders.OrderInfo;
import com.efactory.hub.order.VendorPurchaseOrders.PurchaseOrder;
import com.efactory.hub.quality.HoldPoint;
import com.efactory.hub.quality.QualityGates;
import com.efactory.hub.quality.internal.QualityViews.CtqInput;
import com.efactory.hub.quality.internal.QualityViews.CtqView;
import com.efactory.hub.quality.internal.QualityViews.HoldPointInput;
import com.efactory.hub.quality.internal.QualityViews.HoldPointView;
import com.efactory.hub.quality.internal.QualityViews.QapInput;
import com.efactory.hub.quality.internal.QualityViews.QapView;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.vendor.VendorDirectory;
import com.efactory.hub.vendor.VendorDirectory.VendorCandidate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The QAP of an order and the quality gates (ST-22.1, ST-22.2, D-64). Quality writes the QAP after the order is
 * confirmed and sends it to the client, who approves it or sends it back with a comment. A vendor may report a
 * stage that reaches a hold point only once the QAP is approved, and the next stage only once the hold point is
 * cleared (inspection passed, or failed and conceded by the client).
 */
@Service
class QualityService implements QualityGates {

    private static final Set<String> OPEN_ORDER = Set.of("CONFIRMED", "ACCEPTED_BY_OPERATIONS", "VENDOR_PO_ISSUED",
            "IN_PRODUCTION");

    private final QapRepository qaps;
    private final QapHoldPointRepository holdPoints;
    private final CtqParameterRepository ctqs;
    private final InspectionRepository inspections;
    private final NcrRepository ncrs;
    private final QcPackRepository packs;
    private final VendorPurchaseOrders purchaseOrders;
    private final VendorDirectory vendors;
    private final UserDirectory users;
    private final Files files;
    private final AuditTrail audit;
    private final NotificationSender notifications;

    QualityService(QapRepository qaps, QapHoldPointRepository holdPoints, CtqParameterRepository ctqs,
            InspectionRepository inspections, NcrRepository ncrs, QcPackRepository packs,
            VendorPurchaseOrders purchaseOrders, VendorDirectory vendors, UserDirectory users, Files files,
            AuditTrail audit, NotificationSender notifications) {
        this.qaps = qaps;
        this.holdPoints = holdPoints;
        this.ctqs = ctqs;
        this.inspections = inspections;
        this.ncrs = ncrs;
        this.packs = packs;
        this.purchaseOrders = purchaseOrders;
        this.vendors = vendors;
        this.users = users;
        this.files = files;
        this.audit = audit;
        this.notifications = notifications;
    }

    // ---- QAP: Quality -------------------------------------------------------------------------------------

    /** Quality writes or changes the QAP (ST-22.1); a change after approval starts a new revision. */
    @Transactional
    public void saveQap(UUID orderId, QapInput input) {
        requireStaff(Permissions.QUALITY_MANAGE);
        OrderInfo order = openOrder(orderId);
        Qap qap = qaps.findByOrderId(order.id()).orElseGet(() -> new Qap(order.id()));
        if (qap.getStatus() == Qap.Status.SENT) {
            throw new BusinessException("QAP_WITH_CLIENT", HttpStatus.CONFLICT,
                    "The QAP is with the client for approval; wait for the answer before changing it");
        }
        validate(input);
        Map<String, Object> before = qaps.existsById(qap.getId()) ? qapAudit(qap) : null;
        qap.edit(clean(input.notes()));
        qaps.save(qap);
        holdPoints.deleteByQapId(qap.getId());
        ctqs.deleteByQapId(qap.getId());
        holdPoints.flush();
        ctqs.flush();
        for (HoldPointInput point : input.holdPoints()) {
            holdPoints.save(new QapHoldPoint(qap.getId(), order.id(), point.kind(), point.criteria().trim(),
                    point.location(), point.location() == Location.PRODUCTION_SITE ? clean(point.locationReason())
                    : null, point.location() == Location.TPIA ? clean(point.tpiaName()) : null));
        }
        int position = 1;
        for (CtqInput ctq : input.ctqs()) {
            ctqs.save(new CtqParameter(qap.getId(), order.id(), position++, ctq.holdPoint(), ctq.name().trim(),
                    clean(ctq.specification()), ctq.lowerLimit(), ctq.upperLimit(), clean(ctq.unit()),
                    clean(ctq.method())));
        }
        audit.record("QAP_SAVED", "qap", qap.getId(), order.customerId(), before, qapAudit(qap));
    }

    private static void validate(QapInput input) {
        Set<HoldPoint> kinds = EnumSet.noneOf(HoldPoint.class);
        for (HoldPointInput point : input.holdPoints()) {
            if (!kinds.add(point.kind())) {
                throw invalid("QAP_HOLD_POINT_TWICE", "Each hold point can appear once");
            }
            if (point.location() == Location.PRODUCTION_SITE && clean(point.locationReason()) == null) {
                throw invalid("LOCATION_REASON_REQUIRED", "Inspection at the production site needs a reason: "
                        + "hold points are inspected at the eFactory Hub by default (FR-CF-04)");
            }
            if (point.location() == Location.TPIA && clean(point.tpiaName()) == null) {
                throw invalid("TPIA_NAME_REQUIRED", "Name the third-party inspection agency");
            }
        }
        Set<HoldPoint> checked = EnumSet.noneOf(HoldPoint.class);
        for (CtqInput ctq : input.ctqs()) {
            if (!kinds.contains(ctq.holdPoint())) {
                throw invalid("CTQ_WITHOUT_HOLD_POINT", "\"" + ctq.name() + "\" is checked at the "
                        + ctq.holdPoint().label().toLowerCase() + " hold point, which the QAP does not have");
            }
            if (ctq.lowerLimit() != null && ctq.upperLimit() != null
                    && ctq.lowerLimit().compareTo(ctq.upperLimit()) > 0) {
                throw invalid("CTQ_LIMITS", "\"" + ctq.name() + "\": the lower limit is above the upper limit");
            }
            checked.add(ctq.holdPoint());
        }
        for (HoldPoint kind : kinds) {
            if (!checked.contains(kind)) {
                throw invalid("HOLD_POINT_WITHOUT_CTQ", "Give the " + kind.label().toLowerCase()
                        + " hold point at least one CTQ parameter");
            }
        }
    }

    /** Quality sends the QAP to the client for approval (ST-22.2). */
    @Transactional
    public void sendQap(UUID orderId) {
        requireStaff(Permissions.QUALITY_MANAGE);
        OrderInfo order = openOrder(orderId);
        Qap qap = qaps.findByOrderId(order.id()).orElseThrow(QualityService::qapNotFound);
        if (qap.getStatus() != Qap.Status.DRAFT && qap.getStatus() != Qap.Status.RETURNED) {
            throw new BusinessException("QAP_NOT_DRAFT", HttpStatus.CONFLICT, qap.getStatus() == Qap.Status.SENT
                    ? "The QAP is already with the client" : "The QAP is approved; change it to send a new revision");
        }
        Map<String, Object> before = qapAudit(qap);
        qap.send(Caller.requireUserId());
        qaps.save(qap);
        audit.record("QAP_SENT", "qap", qap.getId(), order.customerId(), before, qapAudit(qap));
        tellClient(order, "QAP for order " + order.orderNumber() + " ready for your approval",
                "factoryHub Quality has prepared the quality assurance plan (revision " + qap.getRevision()
                        + ") for order " + order.orderNumber() + ": the CTQ parameters, the hold points and where "
                        + "they are inspected.\n\nSign in to factoryHub and open the order to approve it or send "
                        + "us your comments. Production hold points wait for your approval.");
    }

    // ---- QAP: client --------------------------------------------------------------------------------------

    /** The client approves the QAP or sends it back with a comment (ST-22.2). */
    @Transactional
    public void decideQap(UUID orderId, boolean approved, String comment) {
        OrderInfo order = clientOrder(orderId);
        Caller.requirePermission(Permissions.QUALITY_APPROVE);
        Qap qap = qaps.findByOrderId(order.id()).filter(found -> found.getStatus() != Qap.Status.DRAFT)
                .orElseThrow(QualityService::qapNotFound);
        if (qap.getStatus() != Qap.Status.SENT) {
            throw new BusinessException("QAP_NOT_SENT", HttpStatus.CONFLICT, "This QAP is not waiting for approval");
        }
        Map<String, Object> before = qapAudit(qap);
        qap.decide(approved, Caller.requireUserId(), approved ? null : comment.trim());
        qaps.save(qap);
        audit.record(approved ? "QAP_APPROVED" : "QAP_RETURNED", "qap", qap.getId(), order.customerId(), before,
                qapAudit(qap));
        tellQuality("QAP for order " + order.orderNumber() + (approved ? " approved" : " returned by the client"),
                approved ? "The client approved revision " + qap.getRevision() + " of the QAP for order "
                        + order.orderNumber() + ". Vendors can now report hold-point stages."
                        : "The client sent the QAP for order " + order.orderNumber() + " back:\n\n" + comment.trim());
    }

    // ---- Views --------------------------------------------------------------------------------------------

    Optional<Qap> qap(UUID orderId) {
        return qaps.findByOrderId(orderId);
    }

    QapView qapView(Qap qap, boolean withReasons, boolean withClientComment) {
        List<HoldPointView> points = sortedHoldPoints(qap).stream().map(point -> new HoldPointView(point.getKind(),
                point.getKind().label(), point.getCriteria(), point.getLocation(),
                withReasons ? point.getLocationReason() : null, point.getTpiaName())).toList();
        List<CtqView> parameters = ctqs.findByQapIdOrderByPosition(qap.getId()).stream()
                .map(ctq -> new CtqView(ctq.getId(), ctq.getHoldPoint(), ctq.getName(), ctq.getSpecification(),
                        ctq.getLowerLimit(), ctq.getUpperLimit(), ctq.getUnit(), ctq.getMethod())).toList();
        return new QapView(qap.getId(), qap.getStatus().name(), qap.getRevision(), qap.getNotes(), qap.getSentAt(),
                qap.getDecidedAt(), withClientComment ? qap.getClientComment() : null, points, parameters);
    }

    List<QapHoldPoint> sortedHoldPoints(Qap qap) {
        return holdPoints.findByQapIdOrderByKind(qap.getId()).stream()
                .sorted(Comparator.comparing(QapHoldPoint::getKind)).toList();
    }

    List<CtqParameter> ctqsAt(Qap qap, HoldPoint holdPoint) {
        return ctqs.findByQapIdOrderByPosition(qap.getId()).stream()
                .filter(ctq -> ctq.getHoldPoint() == holdPoint).toList();
    }

    Optional<QapHoldPoint> holdPoint(Qap qap, HoldPoint kind) {
        return holdPoints.findByQapIdOrderByKind(qap.getId()).stream().filter(point -> point.getKind() == kind)
                .findFirst();
    }

    // ---- Gates (QualityGates) -----------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Optional<String> blockReason(UUID orderId, UUID vendorPoId, HoldPoint holdPoint, List<HoldPoint> earlier) {
        if (holdPoint == null && earlier.isEmpty()) {
            return Optional.empty();
        }
        Optional<Qap> qap = qaps.findByOrderId(orderId).filter(found -> found.getStatus() == Qap.Status.APPROVED);
        if (qap.isEmpty()) {
            return Optional.of("The quality plan (QAP) is not approved yet: factoryHub will tell you when it is");
        }
        Set<HoldPoint> planned = holdPoints.findByQapIdOrderByKind(qap.get().getId()).stream()
                .map(QapHoldPoint::getKind).collect(Collectors.toCollection(() -> EnumSet.noneOf(HoldPoint.class)));
        for (HoldPoint before : earlier) {
            if (planned.contains(before) && !cleared(vendorPoId, before)) {
                return Optional.of("Waiting for the " + before.label().toLowerCase()
                        + " inspection to pass before the next stage");
            }
        }
        return Optional.empty();
    }

    @Override
    @Transactional(readOnly = true)
    public void checkBeforeStage(UUID orderId, UUID vendorPoId, HoldPoint holdPoint, List<HoldPoint> earlier) {
        blockReason(orderId, vendorPoId, holdPoint, earlier).ifPresent(reason -> {
            throw new BusinessException(reason.startsWith("The quality plan") ? "QAP_NOT_APPROVED"
                    : "HOLD_POINT_NOT_CLEARED", HttpStatus.CONFLICT, reason);
        });
    }

    @Override
    @Transactional
    public void stageReached(UUID orderId, UUID vendorPoId, HoldPoint holdPoint) {
        if (holdPoint == null) {
            return;
        }
        Optional<Qap> qap = qaps.findByOrderId(orderId).filter(found -> found.getStatus() == Qap.Status.APPROVED);
        Optional<QapHoldPoint> point = qap.flatMap(found -> holdPoint(found, holdPoint));
        if (point.isEmpty()) {
            return;
        }
        List<Inspection> earlier = inspections.findByVendorPoIdAndHoldPointOrderByAttemptDesc(vendorPoId, holdPoint);
        if (!earlier.isEmpty()) {
            return; // already requested, under way or done (a correction re-reported the stage)
        }
        openInspection(orderId, vendorPoId, point.get(), 1);
    }

    /** Opens an inspection of a hold point on a PO, with the QAP's location, and tells Quality. */
    Inspection openInspection(UUID orderId, UUID vendorPoId, QapHoldPoint point, int attempt) {
        Inspection inspection = inspections.save(new Inspection(orderId, vendorPoId, point.getKind(), attempt,
                point.getLocation(), point.getLocationReason(), point.getTpiaName()));
        PurchaseOrder po = purchaseOrders.byId(vendorPoId).orElseThrow();
        audit.record("INSPECTION_REQUESTED", "inspection", inspection.getId(), po.vendorId(), null,
                inspection.auditView());
        String order = purchaseOrders.order(orderId).map(OrderInfo::orderNumber).orElse("the order");
        tellQuality(point.getKind().label() + " inspection" + (attempt > 1 ? " (re-inspection " + attempt + ")" : "")
                        + " requested on " + po.poNumber(),
                vendorName(po.vendorId()) + " has reached the " + point.getKind().label().toLowerCase()
                        + " hold point on purchase order " + po.poNumber() + " (order " + order + ", Ref No. "
                        + po.refNo() + ").\n\nOpen Quality → Inspections in the factoryHub back office to schedule "
                        + "it. Default location: " + locationName(point.getLocation(), point.getTpiaName()) + ".");
        return inspection;
    }

    /** A hold point is cleared on a PO when its latest inspection passed, or failed and the client conceded. */
    boolean cleared(UUID vendorPoId, HoldPoint holdPoint) {
        List<Inspection> all = inspections.findByVendorPoIdAndHoldPointOrderByAttemptDesc(vendorPoId, holdPoint);
        if (all.isEmpty()) {
            return false;
        }
        Inspection latest = all.getFirst();
        if (latest.getStatus() == Inspection.Status.PASSED) {
            return true;
        }
        return latest.getStatus() == Inspection.Status.FAILED
                && ncrs.findByInspectionId(latest.getId()).map(Ncr::conceded).orElse(false);
    }

    /** What still stops the order's quality gate, in words; empty when every hold point is cleared. */
    List<String> unclearedHoldPoints(UUID orderId) {
        List<String> missing = new ArrayList<>();
        Optional<Qap> qap = qaps.findByOrderId(orderId).filter(found -> found.getStatus() == Qap.Status.APPROVED);
        if (qap.isEmpty()) {
            missing.add("The client has not approved the QAP");
            return missing;
        }
        List<QapHoldPoint> points = sortedHoldPoints(qap.get());
        for (PurchaseOrder po : purchaseOrders.ofOrder(orderId)) {
            for (QapHoldPoint point : points) {
                if (!cleared(po.id(), point.getKind())) {
                    missing.add(po.poNumber() + ": " + point.getKind().label().toLowerCase() + " hold point not "
                            + "cleared");
                }
            }
        }
        return missing;
    }

    /** Every hold point of the approved QAP cleared on every vendor PO (false without a PO or approved QAP). */
    boolean holdPointsCleared(UUID orderId) {
        return !purchaseOrders.ofOrder(orderId).isEmpty() && unclearedHoldPoints(orderId).isEmpty();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean dispatchReady(UUID orderId) {
        return !purchaseOrders.ofOrder(orderId).isEmpty() && unclearedHoldPoints(orderId).isEmpty()
                && packs.findByOrderId(orderId).map(pack -> pack.getStatus() == QcPack.Status.APPROVED).orElse(false);
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> dispatchMissing(UUID orderId) {
        List<String> missing = new ArrayList<>();
        if (purchaseOrders.ofOrder(orderId).isEmpty()) {
            missing.add("No vendor PO has been issued");
            return missing;
        }
        missing.addAll(unclearedHoldPoints(orderId));
        if (!packs.findByOrderId(orderId).map(pack -> pack.getStatus() == QcPack.Status.APPROVED).orElse(false)) {
            missing.add("The client has not approved the QC documents");
        }
        return missing;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Instant> inspectionPassed(UUID vendorPoId) {
        Optional<PurchaseOrder> po = purchaseOrders.byId(vendorPoId);
        if (po.isEmpty()) {
            return Optional.empty();
        }
        Optional<Qap> qap = qaps.findByOrderId(po.get().orderId())
                .filter(found -> found.getStatus() == Qap.Status.APPROVED);
        if (qap.isEmpty()) {
            return Optional.empty();
        }
        Instant latest = null;
        for (QapHoldPoint point : sortedHoldPoints(qap.get())) {
            if (!cleared(vendorPoId, point.getKind())) {
                return Optional.empty();
            }
            Inspection inspection = inspections.findByVendorPoIdAndHoldPointOrderByAttemptDesc(vendorPoId,
                    point.getKind()).getFirst();
            Instant at = inspection.getStatus() == Inspection.Status.PASSED ? inspection.getInspectedAt()
                    : ncrs.findByInspectionId(inspection.getId()).map(Ncr::getUpdatedAt)
                            .orElse(inspection.getInspectedAt());
            if (at != null && (latest == null || at.isAfter(latest))) {
                latest = at;
            }
        }
        return Optional.ofNullable(latest);
    }

    // ---- Shared helpers -----------------------------------------------------------------------------------

    OrderInfo order(UUID orderId) {
        return purchaseOrders.order(orderId).orElseThrow(QualityService::orderNotFound);
    }

    /** A confirmed order that is not cancelled. */
    OrderInfo openOrder(UUID orderId) {
        OrderInfo order = order(orderId);
        if (!OPEN_ORDER.contains(order.status())) {
            throw new BusinessException("ORDER_NOT_OPEN", HttpStatus.CONFLICT,
                    "Quality work starts once Sales confirms the order, and stops if it is cancelled");
        }
        return order;
    }

    /** The calling customer's own order. */
    OrderInfo clientOrder(UUID orderId) {
        UUID tenant = Caller.requireTenant(Audience.CUSTOMER);
        return purchaseOrders.order(orderId).filter(order -> order.customerId().equals(tenant))
                .orElseThrow(QualityService::orderNotFound);
    }

    /** The calling vendor's own PO; the vendor must hold po:respond and be approved for jobs (FR-WF-02). */
    PurchaseOrder vendorPo(String poNumber) {
        UUID vendorId = Caller.requireTenant(Audience.VENDOR);
        Caller.requirePermission(Permissions.PO_RESPOND);
        if (!vendors.mayReceiveRfqs(vendorId)) {
            throw new BusinessException("VENDOR_NOT_APPROVED", HttpStatus.FORBIDDEN,
                    "Purchase orders are open to active vendors only");
        }
        return purchaseOrders.ofVendor(vendorId, poNumber).orElseThrow(() -> new BusinessException("PO_NOT_FOUND",
                HttpStatus.NOT_FOUND, "Purchase order not found"));
    }

    static void requireStaff(String permission) {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(permission);
    }

    String vendorName(UUID vendorId) {
        return vendors.candidate(vendorId).map(VendorCandidate::companyName).orElse("Vendor");
    }

    /** Names of the order's POs' vendors, by PO id, for staff views. */
    Map<UUID, PurchaseOrder> posOf(UUID orderId) {
        Map<UUID, PurchaseOrder> pos = new LinkedHashMap<>();
        purchaseOrders.ofOrder(orderId).forEach(po -> pos.put(po.id(), po));
        return pos;
    }

    Optional<PurchaseOrder> po(UUID vendorPoId) {
        return purchaseOrders.byId(vendorPoId);
    }

    String userName(UUID userId) {
        return userId == null ? null : users.find(userId).map(Contact::displayName).orElse(null);
    }

    String fileName(UUID fileId) {
        return fileId == null ? null : files.find(fileId).map(FileInfo::fileName).orElse(null);
    }

    Optional<FileInfo> fileInfo(UUID fileId) {
        return files.find(fileId);
    }

    FileInfo requireFile(UUID fileId, FilePurpose purpose, UUID tenantId) {
        return files.requireUsable(fileId, purpose, tenantId);
    }

    List<Contact> inspectors() {
        return users.activeStaffWithPermission(Permissions.QUALITY_MANAGE);
    }

    void tellQuality(String subject, String body) {
        List<String> to = users.activeStaffWithPermission(Permissions.QUALITY_MANAGE).stream().map(Contact::email)
                .filter(Objects::nonNull).distinct().toList();
        AfterCommit.run(() -> to.forEach(email -> notifications.send(new EmailMessage(email, subject, body))));
    }

    /** Email to the client's users; never names a vendor (FR-CF-02). */
    void tellClient(OrderInfo order, String subject, String body) {
        List<String> to = users.companyEditors(order.customerId()).stream().map(Contact::email)
                .filter(Objects::nonNull).distinct().toList();
        AfterCommit.run(() -> to.forEach(email -> notifications.send(new EmailMessage(email, subject, body))));
    }

    /** Email to the vendor's users; never names the client. */
    void tellVendor(UUID vendorId, String subject, String body) {
        List<String> to = users.companyEditors(vendorId).stream().map(Contact::email).filter(Objects::nonNull)
                .distinct().toList();
        AfterCommit.run(() -> to.forEach(email -> notifications.send(new EmailMessage(email, subject, body))));
    }

    static String locationName(Location location, String tpiaName) {
        return switch (location) {
            case HUB -> "eFactory Hub";
            case TPIA -> "third-party inspection agency" + (tpiaName == null ? "" : " (" + tpiaName + ")");
            case PRODUCTION_SITE -> "production site";
        };
    }

    private Map<String, Object> qapAudit(Qap qap) {
        Map<String, Object> view = qap.auditView();
        if (qaps.existsById(qap.getId())) {
            view.put("holdPoints", holdPoints.findByQapIdOrderByKind(qap.getId()).stream().map(point -> {
                Map<String, Object> map = new HashMap<>();
                map.put("kind", point.getKind());
                map.put("criteria", point.getCriteria());
                map.put("location", point.getLocation());
                map.put("locationReason", point.getLocationReason());
                map.put("tpiaName", point.getTpiaName());
                return map;
            }).toList());
            view.put("ctqs", ctqs.findByQapIdOrderByPosition(qap.getId()).stream().map(ctq -> {
                Map<String, Object> map = new HashMap<>();
                map.put("holdPoint", ctq.getHoldPoint());
                map.put("name", ctq.getName());
                map.put("specification", ctq.getSpecification());
                map.put("lowerLimit", ctq.getLowerLimit());
                map.put("upperLimit", ctq.getUpperLimit());
                map.put("unit", ctq.getUnit());
                return map;
            }).toList());
        }
        return view;
    }

    static String clean(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    static BusinessException invalid(String code, String message) {
        return new BusinessException(code, HttpStatus.BAD_REQUEST, message);
    }

    static BusinessException orderNotFound() {
        return new BusinessException("ORDER_NOT_FOUND", HttpStatus.NOT_FOUND, "Order not found");
    }

    static BusinessException qapNotFound() {
        return new BusinessException("QAP_NOT_FOUND", HttpStatus.NOT_FOUND, "No QAP for this order yet");
    }
}

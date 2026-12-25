package com.efactory.hub.production.internal;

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
import com.efactory.hub.production.internal.ProductionProperties.Stage;
import com.efactory.hub.production.internal.ProductionViews.ClientTracking;
import com.efactory.hub.production.internal.ProductionViews.CorrectionInput;
import com.efactory.hub.production.internal.ProductionViews.PlanInput;
import com.efactory.hub.production.internal.ProductionViews.PlannedDate;
import com.efactory.hub.production.internal.ProductionViews.PoProduction;
import com.efactory.hub.production.internal.ProductionViews.StageDue;
import com.efactory.hub.production.internal.ProductionViews.StageSetting;
import com.efactory.hub.production.internal.ProductionViews.StageUpdateInput;
import com.efactory.hub.production.internal.ProductionViews.StageView;
import com.efactory.hub.production.internal.ProductionViews.TrackingStage;
import com.efactory.hub.production.internal.ProductionViews.UpdateView;
import com.efactory.hub.production.internal.ProductionViews.VendorProduction;
import com.efactory.hub.production.internal.ProductionViews.VendorStageDue;
import com.efactory.hub.quality.HoldPoint;
import com.efactory.hub.quality.QualityGates;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.vendor.VendorDirectory;
import com.efactory.hub.vendor.VendorDirectory.VendorCandidate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Production tracking (EP-21, D-61). Vendors report the configured stages on an acknowledged PO, one at a time and
 * in order; Operations sees planned against actual dates, edits the plan and corrects a wrong stage with a reason;
 * the client sees the stages under their own names, the least advanced PO first, and nothing about the vendor.
 */
@Service
class ProductionService {

    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final ProductionProperties properties;
    private final StagePlanRepository plans;
    private final StageUpdateRepository updates;
    private final VendorPurchaseOrders purchaseOrders;
    private final VendorDirectory vendors;
    private final Files files;
    private final UserDirectory users;
    private final AuditTrail audit;
    private final NotificationSender notifications;
    private final QualityGates quality;

    ProductionService(ProductionProperties properties, StagePlanRepository plans, StageUpdateRepository updates,
            VendorPurchaseOrders purchaseOrders, VendorDirectory vendors, Files files, UserDirectory users,
            AuditTrail audit, NotificationSender notifications, QualityGates quality) {
        this.quality = quality;
        this.properties = properties;
        this.plans = plans;
        this.updates = updates;
        this.purchaseOrders = purchaseOrders;
        this.vendors = vendors;
        this.files = files;
        this.users = users;
        this.audit = audit;
        this.notifications = notifications;
    }

    // ---- Settings -----------------------------------------------------------------------------------------

    List<StageSetting> settings() {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        List<Stage> stages = properties.stages();
        return IntStream.range(0, stages.size()).mapToObj(i -> {
            Stage stage = stages.get(i);
            HoldPoint holdPoint = stage.holdPoint();
            return new StageSetting(stage.code(), stage.name(), stage.shownToClient(), i + 1,
                    stage.notifyOperations(), holdPoint == null ? null : holdPoint.name(),
                    holdPoint == null ? null : holdPoint.label());
        }).toList();
    }

    // ---- Vendor -------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public VendorProduction vendorView(String poNumber) {
        UUID vendorId = requireVendor();
        return vendorView(vendorPo(vendorId, poNumber));
    }

    /** The vendor reports the next stage, with an optional note and photo (ST-21.1). */
    @Transactional
    public VendorProduction report(String poNumber, StageUpdateInput input) {
        UUID vendorId = requireVendor();
        PurchaseOrder po = vendorPo(vendorId, poNumber);
        if (po.cancelled()) {
            throw new BusinessException("PO_NOT_OPEN", HttpStatus.CONFLICT, "This purchase order is cancelled");
        }
        if (!po.acknowledged()) {
            throw new BusinessException("PO_NOT_ACKNOWLEDGED", HttpStatus.CONFLICT,
                    "Acknowledge the purchase order before reporting production");
        }
        int target = stageIndex(input.stage());
        List<StagePlan> plan = plan(po);
        int current = currentIndex(plan);
        if (target != current + 1) {
            String next = current + 1 < plan.size() ? properties.stages().get(current + 1).name() : null;
            throw new BusinessException("STAGE_OUT_OF_ORDER", HttpStatus.CONFLICT, next == null
                    ? "Every stage is already reported"
                    : "Stages go in order, one at a time: report \"" + next + "\" next");
        }
        // Quality gates (D-64): a hold-point stage needs the approved QAP; earlier hold points must be cleared.
        quality.checkBeforeStage(po.orderId(), po.id(), properties.stages().get(target).holdPoint(),
                earlierHoldPoints(target));
        UUID photoId = input.photoFileId() == null ? null
                : files.requireUsable(input.photoFileId(), FilePurpose.PRODUCTION_PHOTO, vendorId).id();
        Map<String, Object> before = stageMap(stageCode(current));
        plan.get(target).reached(Instant.now());
        plans.saveAll(plan);
        String note = clean(input.note());
        updates.save(new StageUpdate(po.id(), po.orderId(), input.stage(), StageUpdate.Kind.VENDOR, note, photoId));
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("stage", input.stage());
        after.put("note", note);
        after.put("photoFileId", photoId);
        audit.record("PRODUCTION_STAGE_REACHED", "vendor_po", po.id(), vendorId, before, after);
        if (current < 0) {
            purchaseOrders.productionStarted(po.orderId(), po.poNumber());
        }
        Stage stage = properties.stages().get(target);
        quality.stageReached(po.orderId(), po.id(), stage.holdPoint());
        if (stage.notifyOperations()) {
            tellOperations(po, stage, note);
        }
        return vendorView(po);
    }

    private VendorProduction vendorView(PurchaseOrder po) {
        List<StagePlan> plan = plan(po);
        int current = currentIndex(plan);
        boolean open = po.acknowledged() && !po.cancelled() && current + 1 < plan.size();
        Stage next = open ? properties.stages().get(current + 1) : null;
        String blockedBy = next == null ? null : quality.blockReason(po.orderId(), po.id(), next.holdPoint(),
                earlierHoldPoints(current + 1)).orElse(null);
        return new VendorProduction(po.poNumber(), stageCode(current), stageName(current),
                next == null ? null : next.code(), next == null ? null : next.name(), open && blockedBy == null,
                blockedBy, stageViews(plan), updateViews(po.id(), false));
    }

    // ---- Staff --------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<PoProduction> orderView(UUID orderId) {
        requireStaff(Permissions.ORDER_VIEW);
        order(orderId);
        boolean mayEdit = Caller.hasPermission(Permissions.ORDER_OPERATE);
        return purchaseOrders.ofOrder(orderId).stream().map(po -> {
            List<StagePlan> plan = plan(po);
            int current = currentIndex(plan);
            VendorCandidate vendor = vendors.candidate(po.vendorId()).orElse(null);
            return new PoProduction(po.id(), po.poNumber(), vendor == null ? "Vendor" : vendor.companyName(),
                    vendor == null ? null : vendor.vendorNumber(), po.refNo(), po.acknowledged(), po.dueDate(),
                    stageCode(current), stageName(current), stageViews(plan), updateViews(po.id(), true), mayEdit);
        }).toList();
    }

    /** Operations changes planned dates (ST-21.3); each stage on or after the one before. */
    @Transactional
    public List<PoProduction> replan(UUID orderId, UUID vendorPoId, PlanInput input) {
        requireStaff(Permissions.ORDER_OPERATE);
        PurchaseOrder po = staffPo(orderId, vendorPoId);
        List<StagePlan> plan = plan(po);
        Map<String, LocalDate> wanted = new LinkedHashMap<>();
        for (PlannedDate date : input.dates()) {
            stageIndex(date.stage());
            wanted.put(date.stage(), date.plannedDate());
        }
        List<Map<String, Object>> before = plan.stream().map(StagePlan::auditView).toList();
        plan.forEach(row -> {
            LocalDate date = wanted.get(row.getStageCode());
            if (date != null) {
                row.plan(date);
            }
        });
        for (int i = 1; i < plan.size(); i++) {
            if (plan.get(i).getPlannedDate().isBefore(plan.get(i - 1).getPlannedDate())) {
                throw new BusinessException("PLAN_OUT_OF_ORDER", HttpStatus.BAD_REQUEST, "\""
                        + properties.stages().get(i).name() + "\" cannot be planned before \""
                        + properties.stages().get(i - 1).name() + "\"");
            }
        }
        plans.saveAll(plan);
        audit.record("PRODUCTION_PLAN_CHANGED", "vendor_po", po.id(), po.vendorId(), before,
                plan.stream().map(StagePlan::auditView).toList());
        return orderView(orderId);
    }

    /**
     * Operations sets the stage a PO is really at, with a reason (a vendor's wrong update): later stages lose their
     * dates; earlier stages not yet reached get today.
     */
    @Transactional
    public List<PoProduction> correct(UUID orderId, UUID vendorPoId, CorrectionInput input) {
        requireStaff(Permissions.ORDER_OPERATE);
        PurchaseOrder po = staffPo(orderId, vendorPoId);
        if (po.cancelled()) {
            throw new BusinessException("PO_NOT_OPEN", HttpStatus.CONFLICT, "This purchase order is cancelled");
        }
        int target = stageIndex(input.stage());
        List<StagePlan> plan = plan(po);
        int current = currentIndex(plan);
        if (target == current) {
            throw new BusinessException("STAGE_UNCHANGED", HttpStatus.CONFLICT, "The PO is already at this stage");
        }
        Instant now = Instant.now();
        for (int i = 0; i < plan.size(); i++) {
            StagePlan row = plan.get(i);
            if (i > target) {
                row.reached(null);
            } else if (row.getActualAt() == null) {
                row.reached(now);
            }
        }
        plans.saveAll(plan);
        String reason = input.reason().trim();
        updates.save(new StageUpdate(po.id(), po.orderId(), input.stage(), StageUpdate.Kind.CORRECTION, reason,
                null));
        audit.record("PRODUCTION_STAGE_CORRECTED", "vendor_po", po.id(), po.vendorId(),
                stageMap(stageCode(current)), Map.of("stage", input.stage(), "reason", reason));
        // Hold points the correction moved past still get their inspection (D-64).
        for (int i = 0; i <= target; i++) {
            quality.stageReached(po.orderId(), po.id(), properties.stages().get(i).holdPoint());
        }
        if (current < 0) {
            purchaseOrders.productionStarted(po.orderId(), po.poNumber());
        }
        return orderView(orderId);
    }

    // ---- Client -------------------------------------------------------------------------------------------

    /**
     * The order's stages for the client (ST-21.2): the least advanced PO sets the current stage; a stage is done
     * when every PO has reached it. No vendor, note or photo (FR-CF-02).
     */
    @Transactional(readOnly = true)
    public ClientTracking clientView(UUID orderId) {
        UUID tenant = Caller.requireTenant(Audience.CUSTOMER);
        OrderInfo order = purchaseOrders.order(orderId).filter(candidate -> candidate.customerId().equals(tenant))
                .orElseThrow(ProductionService::orderNotFound);
        List<List<StagePlan>> all = purchaseOrders.ofOrder(order.id()).stream().map(this::plan).toList();
        int least = all.stream().mapToInt(ProductionService::currentIndex).min().orElse(-1);
        boolean started = all.stream().anyMatch(plan -> currentIndex(plan) >= 0);
        List<Stage> stages = properties.stages();
        List<TrackingStage> tracking = new ArrayList<>();
        for (int i = 0; i < stages.size(); i++) {
            int index = i;
            boolean everywhere = !all.isEmpty() && all.stream().allMatch(plan -> plan.get(index).getActualAt() != null);
            LocalDate doneOn = everywhere ? all.stream().map(plan -> plan.get(index).getActualAt())
                    .max(Comparator.naturalOrder()).map(at -> LocalDate.ofInstant(at, INDIA)).orElse(null) : null;
            tracking.add(new TrackingStage(stages.get(i).shownToClient(), doneOn, i == least));
        }
        return new ClientTracking(started, least >= 0 ? stages.get(least).shownToClient() : null, tracking);
    }

    // ---- Dashboards ---------------------------------------------------------------------------------------

    /** The vendor's next stage on each acknowledged PO, planned within the coming days or already late. */
    @Transactional(readOnly = true)
    public List<VendorStageDue> vendorDue(int days) {
        UUID vendorId = requireVendor();
        LocalDate until = LocalDate.now(INDIA).plusDays(Math.max(0, days));
        List<VendorStageDue> due = new ArrayList<>();
        for (PurchaseOrder po : purchaseOrders.ofVendor(vendorId)) {
            nextStage(po).filter(next -> po.acknowledged() && !next.getPlannedDate().isAfter(until)).ifPresent(next -> {
                int index = stageIndex(next.getStageCode());
                due.add(new VendorStageDue(po.poNumber(), po.refNo(), next.getStageCode(),
                        properties.stages().get(index).name(), next.getPlannedDate(), isLate(next)));
            });
        }
        due.sort(Comparator.comparing(VendorStageDue::plannedDate));
        return due;
    }

    /** For staff: the next stage of every open PO, planned within the coming days or already late. */
    @Transactional(readOnly = true)
    public List<StageDue> staffDue(int days) {
        requireStaff(Permissions.ORDER_VIEW);
        LocalDate until = LocalDate.now(INDIA).plusDays(Math.max(0, days));
        Map<UUID, String> vendorNames = new LinkedHashMap<>();
        List<StageDue> due = new ArrayList<>();
        for (PurchaseOrder po : purchaseOrders.open()) {
            nextStage(po).filter(next -> !next.getPlannedDate().isAfter(until)).ifPresent(next -> {
                String vendorName = vendorNames.computeIfAbsent(po.vendorId(),
                        id -> vendors.candidate(id).map(VendorCandidate::companyName).orElse("Vendor"));
                String orderNumber = purchaseOrders.order(po.orderId()).map(OrderInfo::orderNumber).orElse(null);
                due.add(new StageDue(po.orderId(), orderNumber, po.poNumber(), vendorName,
                        properties.stages().get(stageIndex(next.getStageCode())).name(), next.getPlannedDate(),
                        isLate(next)));
            });
        }
        due.sort(Comparator.comparing(StageDue::plannedDate));
        return due;
    }

    private java.util.Optional<StagePlan> nextStage(PurchaseOrder po) {
        List<StagePlan> plan = plan(po);
        int current = currentIndex(plan);
        return current + 1 < plan.size() ? java.util.Optional.of(plan.get(current + 1)) : java.util.Optional.empty();
    }

    private static boolean isLate(StagePlan row) {
        return row.getActualAt() == null && row.getPlannedDate().isBefore(LocalDate.now(INDIA));
    }

    // ---- Helpers ------------------------------------------------------------------------------------------

    /** The PO's plan in stage order: stored rows, and for stages without one the default date (not yet saved). */
    private List<StagePlan> plan(PurchaseOrder po) {
        Map<String, StagePlan> stored = plans.findByVendorPoId(po.id()).stream()
                .collect(Collectors.toMap(StagePlan::getStageCode, Function.identity()));
        List<Stage> stages = properties.stages();
        LocalDate issued = LocalDate.ofInstant(po.issuedAt(), INDIA);
        long days = Math.max(0, ChronoUnit.DAYS.between(issued, po.dueDate()));
        List<StagePlan> plan = new ArrayList<>();
        for (int i = 0; i < stages.size(); i++) {
            StagePlan row = stored.get(stages.get(i).code());
            if (row == null) {
                // Split evenly back from the due date: the last stage is planned on the due date (D-61).
                LocalDate planned = issued.plusDays(Math.round((double) days * (i + 1) / stages.size()));
                row = new StagePlan(po.id(), po.orderId(), stages.get(i).code(), planned);
            }
            plan.add(row);
        }
        return plan;
    }

    /** The hold points of the stages before the given one. */
    private List<HoldPoint> earlierHoldPoints(int index) {
        return properties.stages().subList(0, Math.max(0, index)).stream().map(Stage::holdPoint)
                .filter(Objects::nonNull).toList();
    }

    private static int currentIndex(List<StagePlan> plan) {
        int current = -1;
        for (int i = 0; i < plan.size(); i++) {
            if (plan.get(i).getActualAt() != null) {
                current = i;
            }
        }
        return current;
    }

    private List<StageView> stageViews(List<StagePlan> plan) {
        LocalDate today = LocalDate.now(INDIA);
        int current = currentIndex(plan);
        List<StageView> views = new ArrayList<>();
        for (int i = 0; i < plan.size(); i++) {
            StagePlan row = plan.get(i);
            boolean done = row.getActualAt() != null;
            views.add(new StageView(row.getStageCode(), properties.stages().get(i).name(), row.getPlannedDate(),
                    row.getActualAt(), done, i == current, !done && row.getPlannedDate().isBefore(today)));
        }
        return views;
    }

    private List<UpdateView> updateViews(UUID vendorPoId, boolean staff) {
        return updates.findByVendorPoIdOrderByCreatedAtDesc(vendorPoId).stream().map(update -> {
            int index = stageIndexOrMinus(update.getStageCode());
            String stageName = index < 0 ? update.getStageCode() : properties.stages().get(index).name();
            String by = update.getKind() == StageUpdate.Kind.CORRECTION && !staff ? "factoryHub"
                    : name(update.getCreatedBy());
            String photoName = update.getPhotoFileId() == null ? null
                    : files.find(update.getPhotoFileId()).map(FileInfo::fileName).orElse(null);
            return new UpdateView(update.getId(), update.getStageCode(), stageName, update.getKind().name(),
                    update.getNote(), update.getPhotoFileId(), photoName, update.getCreatedAt(), by);
        }).toList();
    }

    private int stageIndex(String code) {
        int index = stageIndexOrMinus(code);
        if (index < 0) {
            throw new BusinessException("UNKNOWN_STAGE", HttpStatus.BAD_REQUEST, "Unknown production stage " + code);
        }
        return index;
    }

    private int stageIndexOrMinus(String code) {
        List<Stage> stages = properties.stages();
        for (int i = 0; i < stages.size(); i++) {
            if (stages.get(i).code().equals(code)) {
                return i;
            }
        }
        return -1;
    }

    private String stageCode(int index) {
        return index < 0 ? null : properties.stages().get(index).code();
    }

    private String stageName(int index) {
        return index < 0 ? null : properties.stages().get(index).name();
    }

    /** The caller's vendor, which must hold po:respond and be approved for jobs (FR-WF-02). */
    private UUID requireVendor() {
        UUID vendorId = Caller.requireTenant(Audience.VENDOR);
        Caller.requirePermission(Permissions.PO_RESPOND);
        if (!vendors.mayReceiveRfqs(vendorId)) {
            throw new BusinessException("VENDOR_NOT_APPROVED", HttpStatus.FORBIDDEN,
                    "Purchase orders are open to active vendors only");
        }
        return vendorId;
    }

    private PurchaseOrder vendorPo(UUID vendorId, String poNumber) {
        return purchaseOrders.ofVendor(vendorId, poNumber).orElseThrow(ProductionService::poNotFound);
    }

    private static void requireStaff(String permission) {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(permission);
    }

    private OrderInfo order(UUID orderId) {
        return purchaseOrders.order(orderId).orElseThrow(ProductionService::orderNotFound);
    }

    private PurchaseOrder staffPo(UUID orderId, UUID vendorPoId) {
        order(orderId);
        return purchaseOrders.byId(vendorPoId).filter(po -> po.orderId().equals(orderId))
                .orElseThrow(ProductionService::poNotFound);
    }

    private void tellOperations(PurchaseOrder po, Stage stage, String note) {
        VendorCandidate vendor = vendors.candidate(po.vendorId()).orElse(null);
        String orderNumber = purchaseOrders.order(po.orderId()).map(OrderInfo::orderNumber).orElse("the order");
        String subject = po.poNumber() + " reached \"" + stage.name() + "\"";
        String body = (vendor == null ? "The vendor" : vendor.companyName()) + " reports that purchase order "
                + po.poNumber() + " (order " + orderNumber + ", Ref No. " + po.refNo() + ") reached \"" + stage.name()
                + "\"." + (note == null ? "" : "\n\nNote: " + note)
                + "\n\nOpen the order in the factoryHub back office to see the stages.";
        List<String> to = users.activeStaffWithPermission(Permissions.ORDER_OPERATE).stream().map(Contact::email)
                .filter(Objects::nonNull).distinct().toList();
        AfterCommit.run(() -> to.forEach(email -> notifications.send(new EmailMessage(email, subject, body))));
    }

    private String name(UUID userId) {
        return userId == null ? null : users.find(userId).map(Contact::displayName).orElse(null);
    }

    private static Map<String, Object> stageMap(String stage) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("stage", stage);
        return map;
    }

    private static String clean(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    private static BusinessException poNotFound() {
        return new BusinessException("PO_NOT_FOUND", HttpStatus.NOT_FOUND, "Purchase order not found");
    }

    private static BusinessException orderNotFound() {
        return new BusinessException("ORDER_NOT_FOUND", HttpStatus.NOT_FOUND, "Order not found");
    }
}

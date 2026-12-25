package com.efactory.hub.logistics.internal;

import com.efactory.hub.documents.FileContents;
import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.Files;
import com.efactory.hub.finance.OrderPayments;
import com.efactory.hub.finance.OrderPayments.PaymentPosition;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.iam.UserDirectory.Contact;
import com.efactory.hub.logistics.OrderDelivered;
import com.efactory.hub.logistics.internal.LogisticsViews.BookingInput;
import com.efactory.hub.logistics.internal.LogisticsViews.ClearanceView;
import com.efactory.hub.logistics.internal.LogisticsViews.ClientDispatch;
import com.efactory.hub.logistics.internal.LogisticsViews.ClientShipment;
import com.efactory.hub.logistics.internal.LogisticsViews.ClientShipmentEvent;
import com.efactory.hub.logistics.internal.LogisticsViews.DeliveryInput;
import com.efactory.hub.logistics.internal.LogisticsViews.DispatchRow;
import com.efactory.hub.logistics.internal.LogisticsViews.GateItem;
import com.efactory.hub.logistics.internal.LogisticsViews.PodFileInput;
import com.efactory.hub.logistics.internal.LogisticsViews.PodFileView;
import com.efactory.hub.logistics.internal.LogisticsViews.StaffDispatch;
import com.efactory.hub.logistics.internal.LogisticsViews.StaffShipment;
import com.efactory.hub.logistics.internal.LogisticsViews.TrackingInput;
import com.efactory.hub.logistics.internal.LogisticsViews.TrackingView;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.order.OrderFulfilment;
import com.efactory.hub.order.OrderFulfilment.FulfilmentOrder;
import com.efactory.hub.quality.QualityGates;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Dispatch (EP-24, D-70): the client's clearance, the dispatch gate (inspection and QC documents, payment,
 * clearance), shipment booking with an ETA that includes the inspection buffer, tracking, and proof of delivery.
 * Every change is audit-logged; the client never sees a vendor, a PO, the partner's docket or a staff note.
 */
@Service
class DispatchService {

    static final String GATE = "order-dispatch-ready";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final DispatchClearanceRepository clearances;
    private final ShipmentRepository shipments;
    private final TrackingEventRepository events;
    private final PodFileRepository podFiles;
    private final OrderFulfilment orders;
    private final OrderPayments payments;
    private final QualityGates quality;
    private final Files files;
    private final FileContents contents;
    private final UserDirectory users;
    private final NotificationSender notifications;
    private final AuditTrail audit;
    private final ApplicationEventPublisher publisher;
    private final LogisticsProperties properties;

    DispatchService(DispatchClearanceRepository clearances, ShipmentRepository shipments,
            TrackingEventRepository events, PodFileRepository podFiles, OrderFulfilment orders,
            OrderPayments payments, QualityGates quality, Files files, FileContents contents, UserDirectory users,
            NotificationSender notifications, AuditTrail audit, ApplicationEventPublisher publisher,
            LogisticsProperties properties) {
        this.clearances = clearances;
        this.shipments = shipments;
        this.events = events;
        this.podFiles = podFiles;
        this.orders = orders;
        this.payments = payments;
        this.quality = quality;
        this.files = files;
        this.contents = contents;
        this.users = users;
        this.notifications = notifications;
        this.audit = audit;
        this.publisher = publisher;
        this.properties = properties;
    }

    // ---- The dispatch gate (ST-24.2) ----------------------------------------------------------------------

    /** The three parts of the dispatch gate, with what each still lacks (staff wording). */
    List<GateItem> gate(UUID orderId) {
        List<String> qualityMissing = quality.dispatchMissing(orderId);
        PaymentPosition position = payments.position(orderId);
        boolean cleared = clearances.findByOrderId(orderId).isPresent();
        return List.of(
                new GateItem("QUALITY", "Inspection passed and QC documents approved", qualityMissing.isEmpty(),
                        qualityMissing),
                new GateItem("PAYMENT", "Required payment received", position.dispatchAllowed(),
                        position.dispatchAllowed() ? List.of() : List.of(position.statusName() + ": "
                                + money(position.outstanding()) + " outstanding")),
                new GateItem("CLEARANCE", "Client's dispatch clearance", cleared,
                        cleared ? List.of() : List.of("The client has not cleared dispatch")));
    }

    /** What stops dispatch, in words; empty when every gate passes. */
    @Transactional(readOnly = true)
    public List<String> missing(UUID orderId) {
        List<String> missing = new ArrayList<>();
        for (GateItem item : gate(orderId)) {
            if (!item.passed()) {
                missing.addAll(item.details().isEmpty() ? List.of(item.label()) : item.details());
            }
        }
        return missing;
    }

    // ---- Staff --------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public StaffDispatch staffView(UUID orderId) {
        requireStaff(Permissions.ORDER_VIEW);
        FulfilmentOrder order = confirmedOrder(orderId);
        List<GateItem> gate = gate(orderId);
        boolean ready = gate.stream().allMatch(GateItem::passed);
        Shipment shipment = shipments.findByOrderId(orderId).orElse(null);
        Map<UUID, String> names = new HashMap<>();
        boolean mayManage = Caller.hasPermission(Permissions.LOGISTICS_MANAGE);
        return new StaffDispatch(order.id(), order.orderNumber(), order.status(), gate, ready,
                clearance(orderId, names), shipment == null ? null : staffShipment(shipment, names),
                mayManage && ready && shipment == null && "IN_PRODUCTION".equals(order.status()), mayManage,
                properties.inspectionBufferDays(), properties.hubPickupPoint(), payments.position(orderId)
                        .outstanding());
    }

    /** Orders in production, dispatched or delivered, with what holds them (Dispatch & logistics). */
    @Transactional(readOnly = true)
    public List<DispatchRow> list() {
        requireStaff(Permissions.ORDER_VIEW);
        List<FulfilmentOrder> live = orders.confirmed().stream().filter(order -> Set.of("IN_PRODUCTION",
                "DISPATCHED", "DELIVERED", "VENDOR_PO_ISSUED").contains(order.status())).toList();
        Map<UUID, Shipment> byOrder = new HashMap<>();
        shipments.findByOrderIdIn(live.stream().map(FulfilmentOrder::id).toList())
                .forEach(shipment -> byOrder.put(shipment.getOrderId(), shipment));
        return live.stream().map(order -> {
            Shipment shipment = byOrder.get(order.id());
            List<String> waiting = shipment == null ? gate(order.id()).stream().filter(item -> !item.passed())
                    .map(GateItem::label).toList() : List.of();
            return new DispatchRow(order.id(), order.orderNumber(), order.customerName(), order.status(),
                    order.clientStatusName(), shipment == null && waiting.isEmpty(), waiting,
                    shipment == null ? null : shipment.getStatus().name(),
                    shipment == null ? null : statusName(shipment.getStatus()),
                    shipment == null ? null : shipment.getEta(), shipment == null ? null : shipment.getDeliveredAt());
        }).toList();
    }

    /**
     * Books the shipment: the goods are lifted, so the order moves to Dispatched only when every gate passes
     * (FR-PS-16: no material lifted from the vendor before the payment check).
     */
    @Transactional
    public StaffDispatch book(UUID orderId, BookingInput input) {
        requireStaff(Permissions.LOGISTICS_MANAGE);
        FulfilmentOrder order = confirmedOrder(orderId);
        if (shipments.findByOrderId(orderId).isPresent()) {
            throw new BusinessException("SHIPMENT_EXISTS", HttpStatus.CONFLICT, "The order already has a shipment");
        }
        Shipment.Scope scope = enumValue(Shipment.Scope.class, input.scope(), "scope");
        String address = scope == Shipment.Scope.CLIENT ? properties.hubPickupPoint() : clean(input.deliveryAddress());
        if (address == null) {
            throw new BusinessException("DELIVERY_ADDRESS_REQUIRED", HttpStatus.BAD_REQUEST,
                    "Give the client's delivery address");
        }
        orders.dispatched(orderId, "Shipment booked with " + input.partnerName().trim());
        Shipment shipment = shipments.save(new Shipment(orderId, order.customerId(), scope,
                input.partnerName().trim(), clean(input.docketNumber()), clean(input.ewayBillNumber()), address,
                input.pickupOn(), input.transitDays(), properties.inspectionBufferDays()));
        events.save(new TrackingEvent(shipment.getId(), order.customerId(), Shipment.Status.BOOKED.name(),
                shipment.getEta(), clean(input.note()), Instant.now()));
        audit.record("SHIPMENT_BOOKED", "order", orderId, order.customerId(), null, shipment.auditView());
        tellClient(order, "Dispatched: " + order.orderNumber(), "Order " + order.orderNumber() + " has been "
                + "dispatched. " + (scope == Shipment.Scope.CLIENT ? "It will be ready for you to collect at "
                + address + " by " + DATE.format(shipment.getEta()) + "; we will tell you when it arrives."
                : "Expected delivery to " + address + ": " + DATE.format(shipment.getEta())
                + " (including " + shipment.getBufferDays() + " days for quality inspection)."));
        return staffView(orderId);
    }

    /** Records the next step (or a new ETA, docket or e-way bill) of the shipment (ST-24.5). */
    @Transactional
    public StaffDispatch track(UUID orderId, TrackingInput input) {
        requireStaff(Permissions.LOGISTICS_MANAGE);
        FulfilmentOrder order = confirmedOrder(orderId);
        Shipment shipment = shipments.findByOrderId(orderId).orElseThrow(DispatchService::shipmentNotFound);
        Shipment.Status next = enumValue(Shipment.Status.class, input.status(), "status");
        if (next != shipment.getStatus() && !nextStatuses(shipment).contains(next.name())) {
            throw new BusinessException("SHIPMENT_STEP_NOT_ALLOWED", HttpStatus.CONFLICT, "A shipment that is "
                    + statusName(shipment.getStatus()).toLowerCase() + " cannot move to "
                    + statusName(next).toLowerCase() + (next == Shipment.Status.DELIVERED
                    ? ": record the proof of delivery instead" : ""));
        }
        LocalDate eta = input.eta() == null ? shipment.getEta() : input.eta();
        boolean etaChanged = !eta.equals(shipment.getEta());
        boolean docketChanged = input.docketNumber() != null
                && !Objects.equals(clean(input.docketNumber()), shipment.getDocketNumber());
        boolean ewayChanged = input.ewayBillNumber() != null
                && !Objects.equals(clean(input.ewayBillNumber()), shipment.getEwayBillNumber());
        if (next == shipment.getStatus() && !etaChanged && !docketChanged && !ewayChanged
                && clean(input.note()) == null) {
            throw new BusinessException("NOTHING_CHANGED", HttpStatus.BAD_REQUEST, "Nothing to record");
        }
        Map<String, Object> before = shipment.auditView();
        shipment.update(next, eta, input.docketNumber() == null ? shipment.getDocketNumber()
                : clean(input.docketNumber()), input.ewayBillNumber() == null ? shipment.getEwayBillNumber()
                : clean(input.ewayBillNumber()));
        shipments.save(shipment);
        events.save(new TrackingEvent(shipment.getId(), order.customerId(), next.name(), eta, clean(input.note()),
                Instant.now()));
        audit.record("SHIPMENT_UPDATED", "order", orderId, order.customerId(), before, shipment.auditView());
        if (next == Shipment.Status.READY_FOR_COLLECTION) {
            tellClient(order, "Ready to collect: " + order.orderNumber(), "Order " + order.orderNumber()
                    + " is ready for you to collect at " + shipment.getDeliveryAddress() + ". Please bring a copy "
                    + "of your PO; whoever collects signs the proof of delivery.");
        } else if (etaChanged) {
            tellClient(order, "New delivery date: " + order.orderNumber(), "The expected delivery of order "
                    + order.orderNumber() + " is now " + DATE.format(eta) + ". We will keep you informed.");
        }
        return staffView(orderId);
    }

    /** Proof of delivery: recipient, time, GRN and at least one file; the order is Delivered (ST-24.5). */
    @Transactional
    public StaffDispatch deliver(UUID orderId, DeliveryInput input) {
        requireStaff(Permissions.LOGISTICS_MANAGE);
        FulfilmentOrder order = confirmedOrder(orderId);
        Shipment shipment = shipments.findByOrderId(orderId).orElseThrow(DispatchService::shipmentNotFound);
        if (shipment.getStatus() == Shipment.Status.DELIVERED) {
            throw new BusinessException("SHIPMENT_DELIVERED", HttpStatus.CONFLICT, "The shipment is already delivered");
        }
        Set<UUID> seen = new LinkedHashSet<>();
        List<PodFile> pods = new ArrayList<>();
        for (PodFileInput file : input.files()) {
            if (!seen.add(file.fileId())) {
                continue;
            }
            files.requireUsable(file.fileId(), FilePurpose.PROOF_OF_DELIVERY, null);
            pods.add(new PodFile(shipment.getId(), order.customerId(), enumValue(PodFile.Kind.class, file.kind(),
                    "kind"), file.fileId()));
        }
        Map<String, Object> before = shipment.auditView();
        shipment.delivered(input.deliveredAt(), input.recipientName().trim(), clean(input.grnNumber()),
                clean(input.note()));
        shipments.save(shipment);
        podFiles.saveAll(pods);
        events.save(new TrackingEvent(shipment.getId(), order.customerId(), Shipment.Status.DELIVERED.name(),
                shipment.getEta(), clean(input.note()), input.deliveredAt()));
        orders.delivered(orderId, "Delivered to " + input.recipientName().trim());
        Map<String, Object> after = new LinkedHashMap<>(shipment.auditView());
        after.put("podFileIds", List.copyOf(seen));
        audit.record("SHIPMENT_DELIVERED", "order", orderId, order.customerId(), before, after);
        publisher.publishEvent(new OrderDelivered(orderId, order.customerId(), input.deliveredAt()));
        tellClient(order, "Delivered: " + order.orderNumber(), "Order " + order.orderNumber() + " was delivered on "
                + DATE.format(LocalDate.ofInstant(input.deliveredAt(), INDIA)) + " to " + input.recipientName().trim()
                + ". The proof of delivery is on the order in the factoryHub portal.");
        return staffView(orderId);
    }

    // ---- Client -------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public ClientDispatch clientView(UUID orderId) {
        FulfilmentOrder order = clientOrder(orderId);
        Map<UUID, String> names = new HashMap<>();
        ClearanceView clearance = clearance(orderId, names);
        Shipment shipment = shipments.findByOrderId(orderId).orElse(null);
        List<GateItem> gate = shipment != null ? List.of() : clientGate(orderId);
        return new ClientDispatch(order.id(), order.orderNumber(), gate, clearance,
                clearance == null && Caller.hasPermission(Permissions.DISPATCH_CLEAR) && mayClear(order),
                shipment == null ? null : clientShipment(shipment));
    }

    /** The client clears dispatch (ST-24.1); if payment is still needed, the client is told (FR-PS-16). */
    @Transactional
    public ClientDispatch clear(UUID orderId, String note) {
        FulfilmentOrder order = clientOrder(orderId);
        Caller.requirePermission(Permissions.DISPATCH_CLEAR);
        if (clearances.findByOrderId(orderId).isPresent()) {
            throw new BusinessException("ALREADY_CLEARED", HttpStatus.CONFLICT, "Dispatch is already cleared");
        }
        if (!mayClear(order)) {
            throw new BusinessException("ORDER_NOT_IN_PRODUCTION", HttpStatus.CONFLICT,
                    "Dispatch can be cleared once the order is in production and before it leaves");
        }
        DispatchClearance clearance = clearances.save(new DispatchClearance(orderId, order.customerId(), clean(note),
                Instant.now(), Caller.requireUserId()));
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("clearedAt", clearance.getClearedAt());
        after.put("clearedBy", clearance.getClearedBy());
        after.put("note", clearance.getNote());
        audit.record("DISPATCH_CLEARED", "order", orderId, order.customerId(), null, after);
        payments.requestIfDue(orderId);
        tellLogistics("Dispatch cleared: " + order.orderNumber(), order.customerName() + " cleared dispatch of "
                + order.orderNumber() + (clean(note) == null ? "" : " (" + clean(note) + ")") + ". Open Dispatch & "
                + "logistics to book the shipment once every gate passes.");
        return clientView(orderId);
    }

    @Transactional
    public Download podDownload(UUID orderId, UUID podFileId) {
        FulfilmentOrder order = clientOrder(orderId);
        Shipment shipment = shipments.findByOrderId(orderId).orElseThrow(DispatchService::shipmentNotFound);
        PodFile pod = podFiles.findByShipmentIdOrderByCreatedAt(shipment.getId()).stream()
                .filter(file -> file.getId().equals(podFileId)).findFirst()
                .orElseThrow(() -> new BusinessException("FILE_NOT_FOUND", HttpStatus.NOT_FOUND, "File not found"));
        FileInfo info = files.find(pod.getFileId()).orElseThrow(() -> new BusinessException("FILE_NOT_FOUND",
                HttpStatus.NOT_FOUND, "File not found"));
        byte[] bytes = contents.read(pod.getFileId());
        audit.record("POD_DOWNLOADED", "order", orderId, order.customerId(), null, Map.of("fileId", pod.getFileId()));
        return new Download(info.fileName(), info.contentType(), bytes);
    }

    record Download(String fileName, String contentType, byte[] bytes) {
    }

    // ---- Helpers ------------------------------------------------------------------------------------------

    /** The gate in the client's words: no PO, hold point or vendor. */
    private List<GateItem> clientGate(UUID orderId) {
        PaymentPosition position = payments.position(orderId);
        boolean qualityReady = quality.dispatchReady(orderId);
        boolean cleared = clearances.findByOrderId(orderId).isPresent();
        return List.of(
                new GateItem("QUALITY", "Inspection and QC documents approved", qualityReady, List.of()),
                new GateItem("PAYMENT", "Payment received", position.dispatchAllowed(),
                        position.dispatchAllowed() ? List.of() : List.of(money(position.outstanding())
                                + " outstanding")),
                new GateItem("CLEARANCE", "Your dispatch clearance", cleared, List.of()));
    }

    private static boolean mayClear(FulfilmentOrder order) {
        return "VENDOR_PO_ISSUED".equals(order.status()) || "IN_PRODUCTION".equals(order.status());
    }

    private ClearanceView clearance(UUID orderId, Map<UUID, String> names) {
        return clearances.findByOrderId(orderId).map(found -> new ClearanceView(found.getClearedAt(),
                name(names, found.getClearedBy()), found.getNote())).orElse(null);
    }

    private StaffShipment staffShipment(Shipment shipment, Map<UUID, String> names) {
        List<TrackingView> history = events.findByShipmentIdOrderByOccurredAtAscCreatedAtAsc(shipment.getId())
                .stream().map(event -> new TrackingView(event.getStatus(), statusName(event.getStatus()),
                        event.getEta(), event.getNote(), event.getOccurredAt(), name(names, event.getCreatedBy())))
                .toList();
        return new StaffShipment(shipment.getId(), shipment.getStatus().name(), statusName(shipment.getStatus()),
                shipment.getScope().name(), scopeName(shipment.getScope()), shipment.getPartnerName(),
                shipment.getDocketNumber(), shipment.getEwayBillNumber(), shipment.getDeliveryAddress(),
                shipment.getPickupOn(), shipment.getTransitDays(), shipment.getBufferDays(), shipment.getEta(),
                shipment.getDeliveredAt(), shipment.getRecipientName(), shipment.getGrnNumber(),
                shipment.getPodNote(), history, pods(shipment), nextStatuses(shipment));
    }

    private ClientShipment clientShipment(Shipment shipment) {
        List<ClientShipmentEvent> history = events.findByShipmentIdOrderByOccurredAtAscCreatedAtAsc(shipment.getId())
                .stream().map(event -> new ClientShipmentEvent(event.getStatus(), statusName(event.getStatus()),
                        event.getEta(), event.getOccurredAt())).toList();
        return new ClientShipment(shipment.getStatus().name(), statusName(shipment.getStatus()),
                shipment.getScope().name(), scopeName(shipment.getScope()), shipment.getDeliveryAddress(),
                shipment.getEta(), shipment.getDeliveredAt(), shipment.getRecipientName(), shipment.getGrnNumber(),
                history, pods(shipment));
    }

    private List<PodFileView> pods(Shipment shipment) {
        return podFiles.findByShipmentIdOrderByCreatedAt(shipment.getId()).stream()
                .map(pod -> files.find(pod.getFileId()).map(info -> new PodFileView(pod.getId(), pod.getKind().name(),
                        podKindName(pod.getKind()), info)))
                .flatMap(java.util.Optional::stream).toList();
    }

    /** The steps a shipment may take next by hand; Delivered only with proof of delivery. */
    static List<String> nextStatuses(Shipment shipment) {
        return switch (shipment.getStatus()) {
            case BOOKED -> List.of(Shipment.Status.PICKED_UP.name());
            case PICKED_UP -> List.of(Shipment.Status.IN_TRANSIT.name());
            case IN_TRANSIT -> shipment.getScope() == Shipment.Scope.CLIENT
                    ? List.of(Shipment.Status.READY_FOR_COLLECTION.name()) : List.of();
            case READY_FOR_COLLECTION, DELIVERED -> List.of();
        };
    }

    static String statusName(Shipment.Status status) {
        return statusName(status.name());
    }

    static String statusName(String status) {
        return switch (status) {
            case "BOOKED" -> "Booked";
            case "PICKED_UP" -> "Picked up";
            case "IN_TRANSIT" -> "In transit";
            case "READY_FOR_COLLECTION" -> "Ready for collection at the Hub";
            case "DELIVERED" -> "Delivered";
            default -> status;
        };
    }

    static String scopeName(Shipment.Scope scope) {
        return scope == Shipment.Scope.FACTORY_HUB ? "factoryHub delivers to your works"
                : "You collect from the Hub pick-up point";
    }

    static String podKindName(PodFile.Kind kind) {
        return switch (kind) {
            case SIGNATURE -> "Signature";
            case PHOTO -> "Photo";
            case GRN -> "GRN";
            case OTHER -> "Other";
        };
    }

    private FulfilmentOrder confirmedOrder(UUID orderId) {
        FulfilmentOrder order = orders.summary(orderId).orElseThrow(DispatchService::orderNotFound);
        if (order.orderNumber() == null) {
            throw orderNotFound();
        }
        return order;
    }

    private FulfilmentOrder clientOrder(UUID orderId) {
        UUID tenant = Caller.requireTenant(Audience.CUSTOMER);
        return orders.summary(orderId).filter(order -> order.customerId().equals(tenant))
                .filter(order -> order.orderNumber() != null).orElseThrow(DispatchService::orderNotFound);
    }

    private void tellClient(FulfilmentOrder order, String subject, String body) {
        List<String> to = users.companyEditors(order.customerId()).stream().map(Contact::email)
                .filter(Objects::nonNull).distinct().toList();
        AfterCommit.run(() -> to.forEach(email -> notifications.send(new EmailMessage(email, subject, body))));
    }

    private void tellLogistics(String subject, String body) {
        List<String> to = users.activeStaffWithPermission(Permissions.LOGISTICS_MANAGE).stream().map(Contact::email)
                .filter(Objects::nonNull).distinct().toList();
        AfterCommit.run(() -> to.forEach(email -> notifications.send(new EmailMessage(email, subject, body))));
    }

    private String name(Map<UUID, String> cache, UUID userId) {
        if (userId == null) {
            return null;
        }
        return cache.computeIfAbsent(userId, id -> users.find(id).map(Contact::displayName).orElse(null));
    }

    private static String money(java.math.BigDecimal amount) {
        java.text.NumberFormat format = java.text.NumberFormat.getNumberInstance(Locale.forLanguageTag("en-IN"));
        format.setMinimumFractionDigits(2);
        format.setMaximumFractionDigits(2);
        return "INR " + format.format(amount == null ? java.math.BigDecimal.ZERO : amount);
    }

    static <E extends Enum<E>> E enumValue(Class<E> type, String value, String field) {
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BusinessException("INVALID_" + field.toUpperCase(Locale.ROOT), HttpStatus.BAD_REQUEST,
                    "Unknown " + field + " " + value);
        }
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static void requireStaff(String permission) {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(permission);
    }

    private static BusinessException orderNotFound() {
        return new BusinessException("ORDER_NOT_FOUND", HttpStatus.NOT_FOUND, "Order not found");
    }

    private static BusinessException shipmentNotFound() {
        return new BusinessException("SHIPMENT_NOT_FOUND", HttpStatus.NOT_FOUND, "The order has no shipment yet");
    }
}

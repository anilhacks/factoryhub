package com.efactory.hub.order.internal;

import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.Files;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.iam.UserDirectory.Contact;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.order.OrderCreated;
import com.efactory.hub.order.internal.OrderViews.ClientOrder;
import com.efactory.hub.order.internal.OrderViews.ClientOrderLine;
import com.efactory.hub.order.internal.OrderViews.ClientOrderSummary;
import com.efactory.hub.order.internal.OrderViews.OrderDetail;
import com.efactory.hub.order.internal.OrderViews.OrderLineView;
import com.efactory.hub.order.internal.OrderViews.OrderSummary;
import com.efactory.hub.order.internal.OrderViews.PoInput;
import com.efactory.hub.quotation.AcceptedQuotations;
import com.efactory.hub.quotation.AcceptedQuotations.AcceptedLine;
import com.efactory.hub.quotation.AcceptedQuotations.AcceptedQuotation;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.rfq.RfqQuoting;
import com.efactory.hub.rfq.RfqQuoting.QuotingRfq;
import com.efactory.hub.shared.numbering.BusinessNumbers;
import com.efactory.hub.shared.numbering.NumberType;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.vendor.VendorDirectory;
import com.efactory.hub.vendor.VendorDirectory.VendorCandidate;
import com.efactory.hub.workflow.RecordRef;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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
import java.util.stream.Stream;

/**
 * Orders (EP-19, ST-20.1): the client's PO against its accepted quotation, checked against the quotation total
 * (D-58); Sales confirms it with an Order Number, which locks prices and part revisions and wins the enquiry;
 * Operations accepts it with handover notes. Every change is audit-logged. The client's views never name a vendor
 * or a cost (FR-CF-02).
 */
@Service
class OrderService {

    static final String WORKFLOW = "order";
    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    static final String CONFIRM_TASK = "confirm-order";
    /** The RFQ's task opened when the client accepts a quotation (EP-18). */
    private static final String COLLECT_PO_TASK = "collect-po";
    /** O-11 interim (D-57): "Corporate", told of new orders, is Management. */
    private static final List<String> CORPORATE = List.of("FACTORY_HUB_MANAGEMENT");
    private static final List<String> FINANCE = List.of("FACTORY_HUB_FINANCE");

    private final SalesOrderRepository orders;
    private final OrderLineRepository lines;
    private final VendorPoRepository vendorPos;
    private final AcceptedQuotations accepted;
    private final RfqQuoting quoting;
    private final VendorDirectory vendors;
    private final Files files;
    private final BusinessNumbers numbers;
    private final WorkflowEngine workflow;
    private final UserDirectory users;
    private final AuditTrail audit;
    private final NotificationSender notifications;
    private final ApplicationEventPublisher events;
    private final OrderProperties properties;
    private final VendorPoService vendorPoService;

    OrderService(SalesOrderRepository orders, OrderLineRepository lines, VendorPoRepository vendorPos,
            AcceptedQuotations accepted, RfqQuoting quoting, VendorDirectory vendors, Files files,
            BusinessNumbers numbers, WorkflowEngine workflow, UserDirectory users, AuditTrail audit,
            NotificationSender notifications, ApplicationEventPublisher events, OrderProperties properties,
            VendorPoService vendorPoService) {
        this.orders = orders;
        this.lines = lines;
        this.vendorPos = vendorPos;
        this.accepted = accepted;
        this.quoting = quoting;
        this.vendors = vendors;
        this.files = files;
        this.numbers = numbers;
        this.workflow = workflow;
        this.users = users;
        this.audit = audit;
        this.notifications = notifications;
        this.events = events;
        this.properties = properties;
        this.vendorPoService = vendorPoService;
    }

    // ---- The PO (ST-19.1) ---------------------------------------------------------------------------------

    /**
     * Places an order against the enquiry's accepted quotation: by the client on the portal, or by Sales for a PO
     * that came by email. Sales then checks and confirms it.
     */
    @Transactional
    public UUID place(UUID rfqId, PoInput input) {
        boolean staff = Caller.isStaff();
        QuotingRfq rfq = quoting.rfq(rfqId);
        if (staff) {
            Caller.requirePermission(Permissions.ORDER_CONFIRM);
        } else {
            UUID tenant = Caller.requireTenant(Audience.CUSTOMER);
            if (!tenant.equals(rfq.customerId())) {
                throw notFound();
            }
            Caller.requirePermission(Permissions.RFQ_RAISE);
        }
        AcceptedQuotation quotation = accepted.accepted(rfqId).orElseThrow(() -> new BusinessException(
                "NO_ACCEPTED_QUOTATION", HttpStatus.CONFLICT, "An order needs a quotation the client has accepted"));
        if (orders.existsByRfqIdAndStatusNot(rfqId, SalesOrder.Status.CANCELLED)) {
            throw new BusinessException("ORDER_EXISTS", HttpStatus.CONFLICT, "This enquiry already has an order");
        }
        SalesOrder order = new SalesOrder(rfqId, quotation.customerId(), quotation.id(), quotation.number(),
                staff ? SalesOrder.PoSource.SALES : SalesOrder.PoSource.PORTAL, quotation.partsTotal(),
                quotation.logisticsCharge(), quotation.subtotal(), quotation.gstAmount(), quotation.total(),
                quotation.paymentTerms(), quotation.deliveryTerms());
        applyPo(order, input, staff);
        orders.saveAndFlush(order);
        int position = 0;
        List<OrderLine> locked = new ArrayList<>();
        for (AcceptedLine line : quotation.lines()) {
            locked.add(new OrderLine(order.getId(), position++, line.partId(), line.partLabel(), line.partRevision(),
                    line.description(), line.quantity(), line.unitPrice(), line.gstPercent(), line.leadTimeDays(),
                    line.vendorId(), line.vendorUnitCost(), line.vendorLeadTimeDays()));
        }
        lines.saveAll(locked);
        Map<String, Object> after = order.auditView();
        after.put("lines", locked.stream().map(OrderLine::auditView).toList());
        audit.record("ORDER_PO_RECEIVED", "order", order.getId(), order.getCustomerId(), null, after);
        workflow.closeTasks(rfqId, COLLECT_PO_TASK, "PO received");
        workflow.openTask(WORKFLOW, ref(order, rfq), CONFIRM_TASK, "Check the client's PO and confirm the order",
                Permissions.ORDER_CONFIRM, java.time.Duration.ofDays(1), List.of("FACTORY_HUB_ADMIN"));
        quoting.tellEngineering(rfqId, "PO " + order.getPoNumber() + " received for " + rfq.number(),
                rfq.companyName() + (staff ? "'s PO was recorded" : " placed an order") + " against quotation "
                        + quotation.number() + ": PO " + order.getPoNumber() + ", INR " + money(order.getPoValue())
                        + (order.isPoFlagged() ? ". The PO value differs from the quotation total by "
                        + order.getPoDifferencePercent() + "%; check it before confirming." : ".")
                        + "\n\nConfirm the order in the back office.");
        return order.getId();
    }

    private void applyPo(SalesOrder order, PoInput input, boolean staff) {
        LocalDate today = LocalDate.now(INDIA);
        if (input.poDate().isAfter(today)) {
            throw new BusinessException("PO_DATE_IN_FUTURE", HttpStatus.BAD_REQUEST, "The PO date cannot be after today");
        }
        UUID fileId = null;
        if (input.poFileId() != null) {
            if (staff) {
                throw new BusinessException("PO_FILE_FROM_CLIENT", HttpStatus.BAD_REQUEST,
                        "Only the client attaches the PO file on the portal; record the PO details here");
            }
            fileId = files.requireUsable(input.poFileId(), FilePurpose.CUSTOMER_PO, order.getCustomerId()).id();
        }
        BigDecimal difference = input.poValue().subtract(order.getTotal()).abs().multiply(BigDecimal.valueOf(100))
                .divide(order.getTotal(), 2, RoundingMode.HALF_UP);
        order.po(input.poNumber().trim(), input.poDate(), input.poValue().setScale(2, RoundingMode.HALF_UP), fileId,
                clean(input.note()), difference, difference.compareTo(properties.poTolerancePercent()) > 0);
    }

    /** The client sends a corrected PO after Sales returned it. */
    @Transactional
    public ClientOrder resubmit(UUID orderId, PoInput input) {
        SalesOrder order = clientOrder(orderId);
        Caller.requirePermission(Permissions.RFQ_RAISE);
        if (order.getStatus() != SalesOrder.Status.PO_RETURNED) {
            throw new BusinessException("ORDER_NOT_RETURNED", HttpStatus.CONFLICT,
                    "A PO can be corrected only after factoryHub returned it");
        }
        Map<String, Object> before = order.auditView();
        applyPo(order, input, false);
        QuotingRfq rfq = quoting.rfq(order.getRfqId());
        move(order, rfq, "resubmit-po", null);
        audit.record("ORDER_PO_RESUBMITTED", "order", order.getId(), order.getCustomerId(), before,
                order.auditView());
        quoting.tellEngineering(order.getRfqId(), "Corrected PO for " + rfq.number(),
                rfq.companyName() + " sent a corrected PO " + order.getPoNumber() + " (INR "
                        + money(order.getPoValue()) + "). Confirm the order in the back office.");
        return clientView(order);
    }

    // ---- Confirm, return, accept, cancel (ST-19.2, ST-19.3, ST-20.1) --------------------------------------

    @Transactional
    public OrderDetail confirm(UUID orderId, String note) {
        SalesOrder order = staffOrder(orderId);
        Caller.requirePermission(Permissions.ORDER_CONFIRM);
        String text = clean(note);
        if (order.isPoFlagged() && text == null) {
            throw new BusinessException("NOTE_REQUIRED", HttpStatus.BAD_REQUEST, "The PO value differs from the "
                    + "quotation by " + order.getPoDifferencePercent() + "%: say why the order is confirmed anyway");
        }
        if (order.getStatus() != SalesOrder.Status.PO_RECEIVED) {
            throw new BusinessException("ORDER_NOT_PO_RECEIVED", HttpStatus.CONFLICT,
                    "Only an order with a PO waiting to be checked can be confirmed");
        }
        QuotingRfq rfq = quoting.rfq(order.getRfqId());
        Map<String, Object> before = order.auditView();
        String number = numbers.next(NumberType.ORDER);
        order.confirm(number, Instant.now(), Caller.requireUserId(), text);
        move(order, rfq, "confirm", text);
        audit.record("ORDER_CONFIRMED", "order", order.getId(), order.getCustomerId(), before, order.auditView());
        quoting.moveAsSystem(order.getRfqId(), "win", "Order " + number + " confirmed");
        events.publishEvent(new OrderCreated(order.getId(), number, order.getRfqId(), order.getCustomerId(),
                order.getTotal()));
        announce(order, rfq);
        return detail(orderId);
    }

    /** ST-19.3: the client, Operations, Corporate (Management, O-11 interim) and Finance hear of a new order. */
    private void announce(SalesOrder order, QuotingRfq rfq) {
        quoting.tellClient(order.getRfqId(), "Order " + order.getOrderNumber() + " confirmed",
                "Thank you. Your PO " + order.getPoNumber() + " for " + rfq.number() + " (\"" + rfq.title()
                        + "\") is confirmed as order " + order.getOrderNumber() + ", INR " + money(order.getTotal())
                        + " including GST, at the prices of quotation " + order.getQuotationNumber() + ".\n\n"
                        + "You can follow it under Orders on the factoryHub portal.");
        String subject = "New order " + order.getOrderNumber() + ": " + rfq.companyName();
        String body = "Order " + order.getOrderNumber() + " for " + rfq.companyName() + " (" + rfq.number() + ", \""
                + rfq.title() + "\") is confirmed: INR " + money(order.getTotal()) + " including GST, PO "
                + order.getPoNumber() + ". Operations: accept it and issue the vendor POs in the back office.";
        Set<String> to = new LinkedHashSet<>();
        Stream.of(users.activeStaffWithPermission(Permissions.ORDER_OPERATE), users.activeWithAnyRole(CORPORATE),
                        users.activeWithAnyRole(FINANCE))
                .flatMap(List::stream).map(Contact::email).filter(Objects::nonNull).forEach(to::add);
        to.forEach(address -> email(address, subject, body));
    }

    @Transactional
    public OrderDetail returnPo(UUID orderId, String reason) {
        SalesOrder order = staffOrder(orderId);
        QuotingRfq rfq = quoting.rfq(order.getRfqId());
        Map<String, Object> before = order.auditView();
        String text = reason.trim();
        order.returned(text);
        move(order, rfq, "return-po", text);
        audit.record("ORDER_PO_RETURNED", "order", order.getId(), order.getCustomerId(), before, order.auditView());
        quoting.tellClient(order.getRfqId(), "Your PO " + order.getPoNumber() + " needs a correction",
                "We could not confirm your PO " + order.getPoNumber() + " for " + rfq.number() + " (\"" + rfq.title()
                        + "\"):\n\n" + text + "\n\nOpen Orders on the factoryHub portal to send a corrected PO.");
        return detail(orderId);
    }

    @Transactional
    public OrderDetail accept(UUID orderId, String handoverNotes) {
        SalesOrder order = staffOrder(orderId);
        QuotingRfq rfq = quoting.rfq(order.getRfqId());
        Map<String, Object> before = order.auditView();
        order.accept(Instant.now(), Caller.requireUserId(), clean(handoverNotes));
        move(order, rfq, "accept", clean(handoverNotes));
        audit.record("ORDER_ACCEPTED", "order", order.getId(), order.getCustomerId(), before, order.auditView());
        return detail(orderId);
    }

    @Transactional
    public OrderDetail cancel(UUID orderId, String reason) {
        SalesOrder order = staffOrder(orderId);
        if (!vendorPos.findByOrderIdAndStatusNot(orderId, VendorPo.Status.CANCELLED).isEmpty()) {
            throw new BusinessException("VENDOR_POS_ISSUED", HttpStatus.CONFLICT,
                    "Vendor POs are already issued for this order; they must be settled with the vendors first");
        }
        QuotingRfq rfq = quoting.rfq(order.getRfqId());
        Map<String, Object> before = order.auditView();
        String text = reason.trim();
        order.cancel(text);
        move(order, rfq, "cancel", text);
        audit.record("ORDER_CANCELLED", "order", order.getId(), order.getCustomerId(), before, order.auditView());
        quoting.tellClient(order.getRfqId(), "Order " + Objects.requireNonNullElse(order.getOrderNumber(),
                        "for PO " + order.getPoNumber()) + " cancelled",
                "Your order for " + rfq.number() + " (\"" + rfq.title() + "\", PO " + order.getPoNumber()
                        + ") has been cancelled:\n\n" + text);
        return detail(orderId);
    }

    /** Runs a workflow action on the order and records the new status. */
    void move(SalesOrder order, QuotingRfq rfq, String action, String reason) {
        String next = workflow.perform(WORKFLOW, action, ref(order, rfq), order.getStatus().name(), reason);
        order.moveTo(SalesOrder.Status.valueOf(next));
        orders.save(order);
    }

    // ---- Staff views --------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<OrderSummary> list(String status, String q, UUID rfqId) {
        requireStaffViewer();
        String wanted = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        String needle = q == null || q.isBlank() ? null : q.trim().toLowerCase(Locale.ROOT);
        List<SalesOrder> candidates = rfqId != null ? orders.findByRfqIdOrderByCreatedAtDesc(rfqId)
                : orders.findAllByOrderByUpdatedAtDesc();
        Map<UUID, QuotingRfq> rfqs = new HashMap<>();
        List<OrderSummary> rows = new ArrayList<>();
        for (SalesOrder order : candidates) {
            if (wanted != null && !wanted.equals(order.getStatus().name())) {
                continue;
            }
            QuotingRfq rfq = rfqs.computeIfAbsent(order.getRfqId(), quoting::rfq);
            if (needle != null && Stream.of(order.getOrderNumber(), order.getPoNumber(), rfq.number(), rfq.title(),
                    rfq.companyName()).noneMatch(text -> text != null && text.toLowerCase(Locale.ROOT)
                    .contains(needle))) {
                continue;
            }
            rows.add(new OrderSummary(order.getId(), order.getOrderNumber(), order.getRfqId(), rfq.number(),
                    rfq.title(), rfq.companyName(), order.getStatus().name(), statusName(order), order.getPoNumber(),
                    order.isPoFlagged(), order.getTotal(), order.getCreatedAt(), order.getUpdatedAt()));
        }
        return rows;
    }

    @Transactional(readOnly = true)
    public OrderDetail detail(UUID orderId) {
        SalesOrder order = staffOrder(orderId);
        QuotingRfq rfq = quoting.rfq(order.getRfqId());
        List<OrderLine> current = lines.findByOrderIdOrderByPosition(orderId);
        List<VendorPo> pos = vendorPos.findByOrderIdOrderByIssuedAt(orderId);
        Map<UUID, String> poByLine = vendorPoService.poNumberByLine(pos);
        Map<UUID, VendorCandidate> vendorCards = new HashMap<>();
        current.forEach(line -> vendorCards.computeIfAbsent(line.getVendorId(),
                id -> vendors.candidate(id).orElse(null)));
        List<OrderLineView> lineViews = current.stream().map(line -> {
            VendorCandidate vendor = vendorCards.get(line.getVendorId());
            return new OrderLineView(line.getId(), line.getPartLabel(), line.getPartRevision(), line.getDescription(),
                    line.getQuantity(), line.getUnitPrice(), line.amount(), line.getGstPercent(),
                    line.getLeadTimeDays(), line.getVendorId(), vendor == null ? null : vendor.vendorNumber(),
                    vendor == null ? "Unknown vendor" : vendor.companyName(), line.getVendorUnitCost(),
                    line.vendorAmount(), line.getVendorLeadTimeDays(), poByLine.get(line.getId()));
        }).toList();
        BigDecimal vendorCost = current.stream().map(OrderLine::vendorAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean mayIssue = order.getStatus() == SalesOrder.Status.ACCEPTED_BY_OPERATIONS
                && Caller.hasPermission(Permissions.ORDER_OPERATE);
        return new OrderDetail(order.getId(), order.getOrderNumber(), order.getRfqId(), rfq.number(), rfq.title(),
                rfq.companyName(), order.getCustomerId(), order.getQuotationId(), order.getQuotationNumber(),
                order.getStatus().name(), statusName(order), order.getPoSource().name(), order.getPoNumber(),
                order.getPoDate(), order.getPoValue(), order.getPoFileId(), order.getPoNote(),
                order.getPoDifferencePercent(), order.isPoFlagged(), properties.poTolerancePercent(),
                order.getReturnedNote(), order.getConfirmNote(), order.getConfirmedAt(), name(order.getConfirmedBy()),
                order.getAcceptedAt(), name(order.getAcceptedBy()), order.getHandoverNotes(),
                order.getCancelledReason(), order.getPartsTotal(), order.getLogisticsCharge(), order.getSubtotal(),
                order.getGstAmount(), order.getTotal(), vendorCost, order.getPaymentTerms(), order.getDeliveryTerms(),
                lineViews, pos.stream().map(po -> vendorPoService.view(po, vendorCards.get(po.getVendorId())))
                        .toList(),
                mayIssue ? vendorPoService.drafts(order, current, pos, vendorCards) : List.of(),
                workflow.availableActions(WORKFLOW, ref(order, rfq), order.getStatus().name()), mayIssue,
                order.getCreatedAt());
    }

    // ---- Client views -------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<ClientOrderSummary> clientList() {
        UUID tenant = Caller.requireTenant(Audience.CUSTOMER);
        Map<UUID, QuotingRfq> rfqs = new HashMap<>();
        return orders.findByCustomerIdOrderByCreatedAtDesc(tenant).stream().map(order -> {
            QuotingRfq rfq = rfqs.computeIfAbsent(order.getRfqId(), quoting::rfq);
            return new ClientOrderSummary(order.getId(), order.getOrderNumber(), order.getRfqId(), rfq.number(),
                    rfq.title(), order.getStatus().name(), clientStatusName(order.getStatus()), order.getPoNumber(),
                    order.getTotal(), order.getCreatedAt());
        }).toList();
    }

    @Transactional(readOnly = true)
    public ClientOrder clientDetail(UUID orderId) {
        return clientView(clientOrder(orderId));
    }

    private ClientOrder clientView(SalesOrder order) {
        QuotingRfq rfq = quoting.rfq(order.getRfqId());
        List<ClientOrderLine> priced = lines.findByOrderIdOrderByPosition(order.getId()).stream()
                .map(line -> new ClientOrderLine(line.getPartLabel(), line.getPartRevision(), line.getDescription(),
                        line.getQuantity(), line.getUnitPrice(), line.amount(), line.getGstPercent(),
                        line.getLeadTimeDays()))
                .toList();
        return new ClientOrder(order.getId(), order.getOrderNumber(), order.getRfqId(), rfq.number(), rfq.title(),
                order.getQuotationNumber(), order.getStatus().name(), clientStatusName(order.getStatus()),
                order.getPoNumber(), order.getPoDate(), order.getPoValue(), order.getPoFileId(), order.getPoNote(),
                order.getStatus() == SalesOrder.Status.PO_RETURNED ? order.getReturnedNote() : null,
                order.getPartsTotal(), order.getLogisticsCharge(), order.getSubtotal(), order.getGstAmount(),
                order.getTotal(), order.getPaymentTerms(), order.getDeliveryTerms(), order.getConfirmedAt(),
                order.getStatus() == SalesOrder.Status.PO_RETURNED && Caller.hasPermission(Permissions.RFQ_RAISE),
                priced, order.getCreatedAt());
    }

    /** Status names for the client: what happens behind the order is planning, never a vendor (FR-CF-02). */
    static String clientStatusName(SalesOrder.Status status) {
        return switch (status) {
            case PO_RECEIVED -> "PO received, being checked";
            case PO_RETURNED -> "PO returned for correction";
            case CONFIRMED -> "Confirmed";
            case ACCEPTED_BY_OPERATIONS -> "In planning";
            case VENDOR_PO_ISSUED -> "Production scheduled";
            case IN_PRODUCTION -> "In production";
            case DISPATCHED -> "Dispatched";
            case DELIVERED -> "Delivered";
            case CANCELLED -> "Cancelled";
        };
    }

    // ---- Helpers ------------------------------------------------------------------------------------------

    private String statusName(SalesOrder order) {
        return workflow.statusName(WORKFLOW, order.getStatus().name());
    }

    SalesOrder staffOrder(UUID orderId) {
        requireStaffViewer();
        return orders.findById(orderId).orElseThrow(OrderService::notFound);
    }

    private static void requireStaffViewer() {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(Permissions.ORDER_VIEW);
    }

    /** The order, only for a user of its customer; anyone else is told it does not exist. */
    private SalesOrder clientOrder(UUID orderId) {
        UUID tenant = Caller.requireTenant(Audience.CUSTOMER);
        return orders.findById(orderId).filter(order -> order.getCustomerId().equals(tenant))
                .orElseThrow(OrderService::notFound);
    }

    static RecordRef ref(SalesOrder order, QuotingRfq rfq) {
        String number = order.getOrderNumber() != null ? order.getOrderNumber() : "PO " + order.getPoNumber();
        return new RecordRef(order.getId(), order.getCustomerId(), number + " · " + rfq.companyName() + " · "
                + rfq.title(), "/backoffice/orders/" + order.getId());
    }

    static BusinessException notFound() {
        return new BusinessException("ORDER_NOT_FOUND", HttpStatus.NOT_FOUND, "Order not found");
    }

    private String name(UUID userId) {
        return userId == null ? null : users.find(userId).map(Contact::displayName).orElse(null);
    }

    private void email(String to, String subject, String body) {
        AfterCommit.run(() -> notifications.send(new EmailMessage(to, subject, body)));
    }

    static String clean(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    /** INR with Indian digit grouping, for example 2,08,872.00. */
    static String money(BigDecimal amount) {
        BigDecimal value = amount == null ? BigDecimal.ZERO : amount.setScale(2, RoundingMode.HALF_UP);
        String digits = value.abs().toPlainString();
        String whole = digits.substring(0, digits.indexOf('.'));
        StringBuilder grouped = new StringBuilder();
        int length = whole.length();
        if (length <= 3) {
            grouped.append(whole);
        } else {
            String head = whole.substring(0, length - 3);
            for (int index = 0; index < head.length(); index++) {
                if (index > 0 && (head.length() - index) % 2 == 0) {
                    grouped.append(',');
                }
                grouped.append(head.charAt(index));
            }
            grouped.append(',').append(whole.substring(length - 3));
        }
        return (value.signum() < 0 ? "-" : "") + grouped + digits.substring(digits.indexOf('.'));
    }

    static Map<String, Object> mapOf(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int index = 0; index < pairs.length; index += 2) {
            map.put((String) pairs[index], pairs[index + 1]);
        }
        return map;
    }
}

package com.efactory.hub.finance.internal;

import com.efactory.hub.finance.OrderPayments;
import com.efactory.hub.finance.internal.FinanceViews.ClientPayments;
import com.efactory.hub.finance.internal.FinanceViews.ClientReceipt;
import com.efactory.hub.finance.internal.FinanceViews.CostInput;
import com.efactory.hub.finance.internal.FinanceViews.CostView;
import com.efactory.hub.finance.internal.FinanceViews.MarginPoLine;
import com.efactory.hub.finance.internal.FinanceViews.MarginView;
import com.efactory.hub.finance.internal.FinanceViews.ReceiptInput;
import com.efactory.hub.finance.internal.FinanceViews.ReceiptView;
import com.efactory.hub.finance.internal.FinanceViews.ReceivableRow;
import com.efactory.hub.finance.internal.FinanceViews.StaffPayments;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.iam.UserDirectory.Contact;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.order.OrderFulfilment;
import com.efactory.hub.order.OrderFulfilment.FulfilmentOrder;
import com.efactory.hub.order.OrderFulfilment.VendorPoAmount;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.vendor.VendorDirectory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Receipts, the payment check before dispatch, order costs and margins (EP-23, D-68). Every change is
 * audit-logged; the client sees what is due and received, never a vendor or a cost.
 */
@Service
class FinanceService implements OrderPayments {

    private final ReceiptRepository receipts;
    private final OrderPaymentRepository payments;
    private final OrderCostRepository costs;
    private final OrderFulfilment orders;
    private final VendorDirectory vendors;
    private final UserDirectory users;
    private final NotificationSender notifications;
    private final AuditTrail audit;

    FinanceService(ReceiptRepository receipts, OrderPaymentRepository payments, OrderCostRepository costs,
            OrderFulfilment orders, VendorDirectory vendors, UserDirectory users, NotificationSender notifications,
            AuditTrail audit) {
        this.receipts = receipts;
        this.payments = payments;
        this.costs = costs;
        this.orders = orders;
        this.vendors = vendors;
        this.users = users;
        this.notifications = notifications;
        this.audit = audit;
    }

    // ---- The payment check (OrderPayments) ----------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public PaymentPosition position(UUID orderId) {
        FulfilmentOrder order = orders.summary(orderId).orElseThrow(FinanceService::orderNotFound);
        return position(order, receipts.findByOrderIdOrderByReceivedOnAscCreatedAtAsc(orderId),
                payments.findByOrderId(orderId).orElse(null));
    }

    @Override
    @Transactional
    public void requestIfDue(UUID orderId) {
        FulfilmentOrder order = orders.summary(orderId).orElseThrow(FinanceService::orderNotFound);
        PaymentPosition position = position(order.id());
        if (position.dispatchAllowed()) {
            return;
        }
        sendRequest(order, position);
        tellFinance("Payment needed before dispatch: " + order.orderNumber(), order.customerName() + " has "
                + money(position.outstanding()) + " outstanding on " + order.orderNumber() + "; dispatch is held "
                + "until it is paid or released.");
    }

    static PaymentPosition position(FulfilmentOrder order, List<Receipt> all, OrderPayment payment) {
        BigDecimal total = order.total() == null ? BigDecimal.ZERO : order.total();
        BigDecimal received = all.stream().filter(receipt -> !receipt.isVoided()).map(Receipt::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal outstanding = total.subtract(received).max(BigDecimal.ZERO);
        boolean released = payment != null && payment.isReleased();
        String status;
        if (outstanding.signum() == 0) {
            status = "PAID";
        } else if (released) {
            status = "RELEASED";
        } else if (received.signum() > 0) {
            status = "PART_PAID";
        } else {
            status = "AWAITING_PAYMENT";
        }
        String name = switch (status) {
            case "PAID" -> "Paid";
            case "RELEASED" -> "Released for dispatch by Finance";
            case "PART_PAID" -> "Part paid";
            default -> "Awaiting payment";
        };
        return new PaymentPosition(total, received, outstanding, status, name,
                outstanding.signum() == 0 || released);
    }

    // ---- Staff --------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public StaffPayments staffView(UUID orderId) {
        requireStaff(Permissions.ORDER_VIEW);
        FulfilmentOrder order = orders.summary(orderId).orElseThrow(FinanceService::orderNotFound);
        List<Receipt> all = receipts.findByOrderIdOrderByReceivedOnAscCreatedAtAsc(orderId);
        OrderPayment payment = payments.findByOrderId(orderId).orElse(null);
        Map<UUID, String> names = new HashMap<>();
        List<ReceiptView> receiptViews = all.stream().map(receipt -> new ReceiptView(receipt.getId(),
                receipt.getAmount(), receipt.getReceivedOn(), receipt.getMethod().name(),
                methodName(receipt.getMethod()), receipt.getReference(), receipt.getNote(), receipt.isVoided(),
                receipt.getVoidReason(), receipt.getVoidedAt(), name(names, receipt.getVoidedBy()),
                name(names, receipt.getCreatedBy()), receipt.getCreatedAt())).toList();
        MarginView margin = Caller.hasPermission(Permissions.FINANCE_VIEW) ? margin(order, names) : null;
        return new StaffPayments(order.id(), order.orderNumber(), position(order, all, payment),
                order.paymentTerms(), receiptViews, payment != null && payment.isReleased(),
                payment == null ? null : payment.getReleaseReason(), payment == null ? null : payment.getReleasedAt(),
                payment == null ? null : name(names, payment.getReleasedBy()),
                payment == null ? null : payment.getLastRequestedAt(), Caller.hasPermission(Permissions.FINANCE_MANAGE),
                margin);
    }

    @Transactional
    public StaffPayments addReceipt(UUID orderId, ReceiptInput input) {
        requireStaff(Permissions.FINANCE_MANAGE);
        FulfilmentOrder order = liveOrder(orderId);
        Receipt.Method method = enumValue(Receipt.Method.class, input.method(), "method");
        Receipt receipt = receipts.save(new Receipt(order.id(), order.customerId(), input.amount(),
                input.receivedOn(), method, input.reference().trim(), clean(input.note())));
        audit.record("PAYMENT_RECEIVED", "payment", order.id(), order.customerId(), null, receipt.auditView());
        PaymentPosition position = position(order.id());
        tellClient(order, "Payment received for " + order.orderNumber(), "We have recorded your payment of "
                + money(input.amount()) + " (reference " + input.reference().trim() + ") against order "
                + order.orderNumber() + ". Received so far: " + money(position.received()) + " of "
                + money(position.total()) + (position.outstanding().signum() > 0 ? "; outstanding: "
                + money(position.outstanding()) : "; the order is paid in full") + ".");
        return staffView(orderId);
    }

    @Transactional
    public StaffPayments voidReceipt(UUID orderId, UUID receiptId, String reason) {
        requireStaff(Permissions.FINANCE_MANAGE);
        FulfilmentOrder order = liveOrder(orderId);
        Receipt receipt = receipts.findById(receiptId).filter(found -> found.getOrderId().equals(order.id()))
                .orElseThrow(() -> new BusinessException("RECEIPT_NOT_FOUND", HttpStatus.NOT_FOUND,
                        "Receipt not found"));
        if (receipt.isVoided()) {
            throw new BusinessException("RECEIPT_VOIDED", HttpStatus.CONFLICT, "The receipt is already voided");
        }
        if (dispatchedOrLater(order)) {
            throw new BusinessException("ORDER_DISPATCHED", HttpStatus.CONFLICT,
                    "The order has left: a receipt can no longer be voided here");
        }
        Map<String, Object> before = receipt.auditView();
        receipt.voidIt(reason.trim(), Caller.requireUserId(), Instant.now());
        receipts.save(receipt);
        audit.record("PAYMENT_VOIDED", "payment", order.id(), order.customerId(), before, receipt.auditView());
        return staffView(orderId);
    }

    /** Releases an order for dispatch before full payment (interim for O-05, D-68): a reason, audit-logged. */
    @Transactional
    public StaffPayments release(UUID orderId, String reason) {
        requireStaff(Permissions.FINANCE_MANAGE);
        FulfilmentOrder order = liveOrder(orderId);
        PaymentPosition position = position(order.id());
        if (position.dispatchAllowed()) {
            throw new BusinessException("PAYMENT_ALREADY_MET", HttpStatus.CONFLICT,
                    "The required payment is already met");
        }
        OrderPayment payment = payment(order);
        Map<String, Object> before = payment.auditView();
        payment.release(reason.trim(), Caller.requireUserId(), Instant.now());
        payments.save(payment);
        audit.record("PAYMENT_RELEASED_FOR_DISPATCH", "payment", order.id(), order.customerId(), before,
                payment.auditView());
        return staffView(orderId);
    }

    /** Emails the client what is outstanding (FR-PS-16). */
    @Transactional
    public StaffPayments request(UUID orderId) {
        requireStaff(Permissions.FINANCE_MANAGE);
        FulfilmentOrder order = liveOrder(orderId);
        PaymentPosition position = position(order.id());
        if (position.outstanding().signum() == 0) {
            throw new BusinessException("PAYMENT_ALREADY_MET", HttpStatus.CONFLICT, "Nothing is outstanding");
        }
        sendRequest(order, position);
        return staffView(orderId);
    }

    @Transactional
    public StaffPayments addCost(UUID orderId, CostInput input) {
        requireStaff(Permissions.FINANCE_MANAGE);
        FulfilmentOrder order = liveOrder(orderId);
        OrderCost cost = costs.save(new OrderCost(order.id(), order.customerId(),
                enumValue(OrderCost.Kind.class, input.kind(), "kind"), input.description().trim(), input.amount()));
        audit.record("ORDER_COST_ADDED", "order_cost", order.id(), order.customerId(), null, cost.auditView());
        return staffView(orderId);
    }

    @Transactional
    public StaffPayments removeCost(UUID orderId, UUID costId) {
        requireStaff(Permissions.FINANCE_MANAGE);
        FulfilmentOrder order = liveOrder(orderId);
        OrderCost cost = costs.findById(costId).filter(found -> found.getOrderId().equals(order.id()))
                .filter(found -> !found.isRemoved())
                .orElseThrow(() -> new BusinessException("COST_NOT_FOUND", HttpStatus.NOT_FOUND, "Cost not found"));
        Map<String, Object> before = cost.auditView();
        cost.remove(Caller.requireUserId(), Instant.now());
        costs.save(cost);
        audit.record("ORDER_COST_REMOVED", "order_cost", order.id(), order.customerId(), before, cost.auditView());
        return staffView(orderId);
    }

    /** Confirmed orders with what is received and outstanding (Finance → Receivables). */
    @Transactional(readOnly = true)
    public List<ReceivableRow> receivables() {
        requireStaff(Permissions.FINANCE_VIEW);
        List<FulfilmentOrder> all = orders.confirmed();
        List<UUID> ids = all.stream().map(FulfilmentOrder::id).toList();
        Map<UUID, List<Receipt>> byOrder = new HashMap<>();
        receipts.findByOrderIdIn(ids).forEach(receipt -> byOrder.computeIfAbsent(receipt.getOrderId(),
                key -> new ArrayList<>()).add(receipt));
        Map<UUID, OrderPayment> paymentByOrder = new HashMap<>();
        payments.findByOrderIdIn(ids).forEach(payment -> paymentByOrder.put(payment.getOrderId(), payment));
        return all.stream().map(order -> new ReceivableRow(order.id(), order.orderNumber(), order.customerName(),
                order.status(), order.clientStatusName(), position(order, byOrder.getOrDefault(order.id(),
                List.of()), paymentByOrder.get(order.id())), order.confirmedAt())).toList();
    }

    // ---- Client -------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public ClientPayments clientView(UUID orderId) {
        UUID tenant = Caller.requireTenant(Audience.CUSTOMER);
        FulfilmentOrder order = orders.summary(orderId).filter(found -> found.customerId().equals(tenant))
                .filter(found -> found.orderNumber() != null).orElseThrow(FinanceService::orderNotFound);
        List<Receipt> all = receipts.findByOrderIdOrderByReceivedOnAscCreatedAtAsc(orderId);
        return new ClientPayments(order.id(), order.orderNumber(), position(order, all,
                payments.findByOrderId(orderId).orElse(null)), order.paymentTerms(),
                all.stream().filter(receipt -> !receipt.isVoided()).map(receipt -> new ClientReceipt(receipt.getId(),
                        receipt.getAmount(), receipt.getReceivedOn(), methodName(receipt.getMethod()),
                        receipt.getReference())).toList());
    }

    // ---- Helpers ------------------------------------------------------------------------------------------

    private MarginView margin(FulfilmentOrder order, Map<UUID, String> names) {
        BigDecimal revenue = order.subtotal() == null ? BigDecimal.ZERO : order.subtotal();
        List<MarginPoLine> lines = new ArrayList<>();
        BigDecimal vendorCost = BigDecimal.ZERO;
        for (VendorPoAmount po : orders.vendorPos(order.id())) {
            BigDecimal total = po.total() == null ? BigDecimal.ZERO : po.total();
            vendorCost = vendorCost.add(total);
            lines.add(new MarginPoLine(po.poNumber(), vendors.candidate(po.vendorId())
                    .map(VendorDirectory.VendorCandidate::companyName).orElse("Vendor"), total));
        }
        List<CostView> costViews = costs.findByOrderIdOrderByCreatedAt(order.id()).stream()
                .filter(cost -> !cost.isRemoved()).map(cost -> new CostView(cost.getId(), cost.getKind().name(),
                        kindName(cost.getKind()), cost.getDescription(), cost.getAmount(),
                        name(names, cost.getCreatedBy()), cost.getCreatedAt())).toList();
        BigDecimal otherCost = costViews.stream().map(CostView::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal margin = revenue.subtract(vendorCost).subtract(otherCost);
        BigDecimal percent = revenue.signum() == 0 ? null
                : margin.multiply(BigDecimal.valueOf(100)).divide(revenue, 2, RoundingMode.HALF_UP);
        return new MarginView(revenue, vendorCost, otherCost, margin, percent, lines, costViews);
    }

    private void sendRequest(FulfilmentOrder order, PaymentPosition position) {
        OrderPayment payment = payment(order);
        payment.requested(Instant.now());
        payments.save(payment);
        audit.recordSystem("PAYMENT_REQUESTED", "payment", order.id(), order.customerId(), null,
                Map.of("outstanding", position.outstanding()));
        tellClient(order, "Payment needed before dispatch: " + order.orderNumber(), "Order " + order.orderNumber()
                + " needs payment before it can be dispatched. Total " + money(position.total()) + ", received "
                + money(position.received()) + ", outstanding " + money(position.outstanding()) + ". Payment "
                + "terms: " + (order.paymentTerms() == null ? "as agreed" : order.paymentTerms()) + ". Dispatch is "
                + "held until the payment is received. Questions? Reply to your relationship manager.");
    }

    private OrderPayment payment(FulfilmentOrder order) {
        return payments.findByOrderId(order.id()).orElseGet(() -> payments.save(new OrderPayment(order.id(),
                order.customerId())));
    }

    private FulfilmentOrder liveOrder(UUID orderId) {
        FulfilmentOrder order = orders.summary(orderId).orElseThrow(FinanceService::orderNotFound);
        if (order.orderNumber() == null || "CANCELLED".equals(order.status())) {
            throw new BusinessException("ORDER_NOT_CONFIRMED", HttpStatus.CONFLICT,
                    "Payments are recorded against confirmed orders only");
        }
        return order;
    }

    private static boolean dispatchedOrLater(FulfilmentOrder order) {
        return "DISPATCHED".equals(order.status()) || "DELIVERED".equals(order.status());
    }

    void tellClient(FulfilmentOrder order, String subject, String body) {
        List<String> to = users.companyEditors(order.customerId()).stream().map(Contact::email)
                .filter(Objects::nonNull).distinct().toList();
        AfterCommit.run(() -> to.forEach(email -> notifications.send(new EmailMessage(email, subject, body))));
    }

    void tellFinance(String subject, String body) {
        List<String> to = users.activeStaffWithPermission(Permissions.FINANCE_MANAGE).stream().map(Contact::email)
                .filter(Objects::nonNull).distinct().toList();
        AfterCommit.run(() -> to.forEach(email -> notifications.send(new EmailMessage(email, subject, body))));
    }

    String name(Map<UUID, String> cache, UUID userId) {
        if (userId == null) {
            return null;
        }
        return cache.computeIfAbsent(userId, id -> users.find(id).map(Contact::displayName).orElse(null));
    }

    static String methodName(Receipt.Method method) {
        return switch (method) {
            case BANK_TRANSFER -> "Bank transfer";
            case CHEQUE -> "Cheque";
            case UPI -> "UPI";
            case CASH -> "Cash";
            case OTHER -> "Other";
        };
    }

    static String kindName(OrderCost.Kind kind) {
        return switch (kind) {
            case LOGISTICS -> "Logistics";
            case INSPECTION -> "Inspection";
            case MATERIAL -> "Material";
            case OTHER -> "Other";
        };
    }

    static String money(BigDecimal amount) {
        NumberFormat format = NumberFormat.getNumberInstance(Locale.forLanguageTag("en-IN"));
        format.setMinimumFractionDigits(2);
        format.setMaximumFractionDigits(2);
        return "INR " + format.format(amount == null ? BigDecimal.ZERO : amount);
    }

    static <E extends Enum<E>> E enumValue(Class<E> type, String value, String field) {
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BusinessException("INVALID_" + field.toUpperCase(Locale.ROOT), HttpStatus.BAD_REQUEST,
                    "Unknown " + field + " " + value);
        }
    }

    static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    static void requireStaff(String permission) {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(permission);
    }

    static BusinessException orderNotFound() {
        return new BusinessException("ORDER_NOT_FOUND", HttpStatus.NOT_FOUND, "Order not found");
    }
}

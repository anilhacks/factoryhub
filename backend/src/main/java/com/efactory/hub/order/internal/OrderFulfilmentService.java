package com.efactory.hub.order.internal;

import com.efactory.hub.order.OrderFulfilment;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.rfq.RfqQuoting;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Orders for payments and dispatch (EP-23, EP-24): see {@link OrderFulfilment}. */
@Service
class OrderFulfilmentService implements OrderFulfilment {

    private final SalesOrderRepository orders;
    private final VendorPoRepository vendorPos;
    private final WorkflowEngine workflow;
    private final RfqQuoting quoting;
    private final AuditTrail audit;

    OrderFulfilmentService(SalesOrderRepository orders, VendorPoRepository vendorPos, WorkflowEngine workflow,
            RfqQuoting quoting, AuditTrail audit) {
        this.orders = orders;
        this.vendorPos = vendorPos;
        this.workflow = workflow;
        this.quoting = quoting;
        this.audit = audit;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<FulfilmentOrder> summary(UUID orderId) {
        return orders.findById(orderId).map(this::view);
    }

    @Override
    @Transactional(readOnly = true)
    public List<FulfilmentOrder> confirmed() {
        return orders.findAllByOrderByUpdatedAtDesc().stream().filter(OrderFulfilmentService::live)
                .sorted(Comparator.comparing(SalesOrder::getConfirmedAt).reversed()).map(this::view).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<FulfilmentOrder> confirmedOfCustomer(UUID customerId) {
        return orders.findByCustomerIdOrderByCreatedAtDesc(customerId).stream().filter(OrderFulfilmentService::live)
                .map(this::view).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<VendorPoAmount> vendorPos(UUID orderId) {
        String number = orders.findById(orderId).map(SalesOrder::getOrderNumber).orElse(null);
        return vendorPos.findByOrderIdAndStatusNot(orderId, VendorPo.Status.CANCELLED).stream()
                .sorted(Comparator.comparing(VendorPo::getIssuedAt)).map(po -> amount(po, number)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<VendorPoAmount> vendorPo(UUID vendorPoId) {
        return vendorPos.findById(vendorPoId).filter(po -> po.getStatus() != VendorPo.Status.CANCELLED)
                .map(po -> amount(po, orderNumber(po.getOrderId())));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<VendorPoAmount> vendorPoOf(UUID vendorId, String poNumber) {
        return vendorPos.findByPoNumberAndVendorId(poNumber, vendorId)
                .filter(po -> po.getStatus() != VendorPo.Status.CANCELLED)
                .map(po -> amount(po, orderNumber(po.getOrderId())));
    }

    @Override
    @Transactional(readOnly = true)
    public List<VendorPoAmount> openVendorPos() {
        Map<UUID, String> numbers = new HashMap<>();
        return vendorPos.findByStatusNotOrderByDueDate(VendorPo.Status.CANCELLED).stream()
                .sorted(Comparator.comparing(VendorPo::getIssuedAt).reversed())
                .map(po -> amount(po, numbers.computeIfAbsent(po.getOrderId(), this::orderNumber))).toList();
    }

    @Override
    @Transactional
    public void dispatched(UUID orderId, String note) {
        move(orderId, SalesOrder.Status.IN_PRODUCTION, "dispatch", "ORDER_DISPATCHED", note);
    }

    @Override
    @Transactional
    public void delivered(UUID orderId, String note) {
        move(orderId, SalesOrder.Status.DISPATCHED, "deliver", "ORDER_DELIVERED", note);
    }

    private void move(UUID orderId, SalesOrder.Status from, String action, String auditAction, String note) {
        SalesOrder order = orders.findById(orderId).orElseThrow(OrderService::notFound);
        if (order.getStatus() != from) {
            throw new BusinessException("ORDER_NOT_" + from.name(), HttpStatus.CONFLICT, "The order is "
                    + workflow.statusName(OrderService.WORKFLOW, order.getStatus().name()).toLowerCase()
                    + ", not " + workflow.statusName(OrderService.WORKFLOW, from.name()).toLowerCase());
        }
        String next = workflow.performAsSystem(OrderService.WORKFLOW, action,
                OrderService.ref(order, quoting.rfq(order.getRfqId())), order.getStatus().name(), note);
        Map<String, Object> before = order.auditView();
        order.moveTo(SalesOrder.Status.valueOf(next));
        orders.save(order);
        audit.recordSystem(auditAction, "order", orderId, order.getCustomerId(), before, order.auditView());
    }

    private static boolean live(SalesOrder order) {
        return order.getOrderNumber() != null && order.getStatus() != SalesOrder.Status.CANCELLED
                && order.getConfirmedAt() != null;
    }

    private String orderNumber(UUID orderId) {
        return orders.findById(orderId).map(SalesOrder::getOrderNumber).orElse(null);
    }

    private FulfilmentOrder view(SalesOrder order) {
        return new FulfilmentOrder(order.getId(), order.getCustomerId(), order.getRfqId(), order.getOrderNumber(),
                order.getStatus().name(), OrderService.clientStatusName(order.getStatus()),
                quoting.rfq(order.getRfqId()).companyName(), order.getSubtotal(), order.getGstAmount(),
                order.getTotal(), order.getLogisticsCharge(), order.getPaymentTerms(), order.getDeliveryTerms(),
                order.getConfirmedAt());
    }

    private static VendorPoAmount amount(VendorPo po, String orderNumber) {
        return new VendorPoAmount(po.getId(), po.getOrderId(), orderNumber, po.getPoNumber(), po.getRefNo(),
                po.getVendorId(), po.getTotal(), po.getPaymentTermsDays(), po.getPaymentTermsNote(),
                po.getIssuedAt());
    }
}

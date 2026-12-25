package com.efactory.hub.order.internal;

import com.efactory.hub.order.VendorPurchaseOrders;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.rfq.RfqQuoting;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
class VendorPurchaseOrdersService implements VendorPurchaseOrders {

    private final VendorPoRepository vendorPos;
    private final SalesOrderRepository orders;
    private final WorkflowEngine workflow;
    private final RfqQuoting quoting;
    private final AuditTrail audit;

    VendorPurchaseOrdersService(VendorPoRepository vendorPos, SalesOrderRepository orders, WorkflowEngine workflow,
            RfqQuoting quoting, AuditTrail audit) {
        this.vendorPos = vendorPos;
        this.orders = orders;
        this.workflow = workflow;
        this.quoting = quoting;
        this.audit = audit;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PurchaseOrder> ofVendor(UUID vendorId, String poNumber) {
        return vendorPos.findByPoNumberAndVendorId(poNumber, vendorId).map(VendorPurchaseOrdersService::view);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PurchaseOrder> byId(UUID vendorPoId) {
        return vendorPos.findById(vendorPoId).map(VendorPurchaseOrdersService::view);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PurchaseOrder> ofOrder(UUID orderId) {
        return vendorPos.findByOrderIdOrderByIssuedAt(orderId).stream()
                .filter(po -> po.getStatus() != VendorPo.Status.CANCELLED).map(VendorPurchaseOrdersService::view)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OrderInfo> order(UUID orderId) {
        return orders.findById(orderId).map(order -> new OrderInfo(order.getId(), order.getCustomerId(),
                order.getOrderNumber(), order.getStatus().name()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PurchaseOrder> ofVendor(UUID vendorId) {
        return vendorPos.findByVendorIdOrderByIssuedAtDesc(vendorId).stream()
                .filter(po -> po.getStatus() != VendorPo.Status.CANCELLED).map(VendorPurchaseOrdersService::view)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PurchaseOrder> open() {
        return vendorPos.findByStatusNotOrderByDueDate(VendorPo.Status.CANCELLED).stream()
                .map(VendorPurchaseOrdersService::view).toList();
    }

    @Override
    @Transactional
    public void productionStarted(UUID orderId, String poNumber) {
        SalesOrder order = orders.findById(orderId).orElseThrow(OrderService::notFound);
        if (order.getStatus() != SalesOrder.Status.VENDOR_PO_ISSUED) {
            return;
        }
        String next = workflow.performAsSystem(OrderService.WORKFLOW, "start-production",
                OrderService.ref(order, quoting.rfq(order.getRfqId())), order.getStatus().name(),
                "First production update on " + poNumber);
        Map<String, Object> before = order.auditView();
        order.moveTo(SalesOrder.Status.valueOf(next));
        orders.save(order);
        audit.recordSystem("ORDER_IN_PRODUCTION", "order", orderId, order.getCustomerId(), before, order.auditView());
    }

    private static PurchaseOrder view(VendorPo po) {
        return new PurchaseOrder(po.getId(), po.getOrderId(), po.getPoNumber(), po.getRefNo(), po.getVendorId(),
                po.getStatus() == VendorPo.Status.ACKNOWLEDGED, po.getStatus() == VendorPo.Status.CANCELLED,
                po.getIssuedAt(), po.getDueDate());
    }
}

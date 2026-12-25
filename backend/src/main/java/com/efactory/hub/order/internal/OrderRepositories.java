package com.efactory.hub.order.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface SalesOrderRepository extends JpaRepository<SalesOrder, UUID> {

    List<SalesOrder> findAllByOrderByUpdatedAtDesc();

    List<SalesOrder> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);

    List<SalesOrder> findByRfqIdOrderByCreatedAtDesc(UUID rfqId);

    boolean existsByRfqIdAndStatusNot(UUID rfqId, SalesOrder.Status status);
}

interface OrderLineRepository extends JpaRepository<OrderLine, UUID> {

    List<OrderLine> findByOrderIdOrderByPosition(UUID orderId);
}

interface VendorPoRepository extends JpaRepository<VendorPo, UUID> {

    List<VendorPo> findByOrderIdOrderByIssuedAt(UUID orderId);

    List<VendorPo> findByVendorIdOrderByIssuedAtDesc(UUID vendorId);

    Optional<VendorPo> findByPoNumberAndVendorId(String poNumber, UUID vendorId);

    List<VendorPo> findByStatusNotOrderByDueDate(VendorPo.Status status);

    List<VendorPo> findByOrderIdAndStatusNot(UUID orderId, VendorPo.Status status);

    List<VendorPo> findByOrderIdInOrderByIssuedAt(Collection<UUID> orderIds);
}

package com.efactory.hub.finance.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface ReceiptRepository extends JpaRepository<Receipt, UUID> {

    List<Receipt> findByOrderIdOrderByReceivedOnAscCreatedAtAsc(UUID orderId);

    List<Receipt> findByOrderIdIn(Collection<UUID> orderIds);
}

interface OrderPaymentRepository extends JpaRepository<OrderPayment, UUID> {

    Optional<OrderPayment> findByOrderId(UUID orderId);

    List<OrderPayment> findByOrderIdIn(Collection<UUID> orderIds);
}

interface OrderCostRepository extends JpaRepository<OrderCost, UUID> {

    List<OrderCost> findByOrderIdOrderByCreatedAt(UUID orderId);
}

interface VendorPayableRepository extends JpaRepository<VendorPayable, UUID> {

    List<VendorPayable> findByVendorPoIdOrderByCreatedAtDesc(UUID vendorPoId);

    List<VendorPayable> findByVendorPoIdIn(Collection<UUID> vendorPoIds);
}

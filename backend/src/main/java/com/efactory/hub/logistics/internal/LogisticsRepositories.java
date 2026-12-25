package com.efactory.hub.logistics.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface DispatchClearanceRepository extends JpaRepository<DispatchClearance, UUID> {

    Optional<DispatchClearance> findByOrderId(UUID orderId);

    List<DispatchClearance> findByOrderIdIn(Collection<UUID> orderIds);
}

interface ShipmentRepository extends JpaRepository<Shipment, UUID> {

    Optional<Shipment> findByOrderId(UUID orderId);

    List<Shipment> findByOrderIdIn(Collection<UUID> orderIds);
}

interface TrackingEventRepository extends JpaRepository<TrackingEvent, UUID> {

    List<TrackingEvent> findByShipmentIdOrderByOccurredAtAscCreatedAtAsc(UUID shipmentId);
}

interface PodFileRepository extends JpaRepository<PodFile, UUID> {

    List<PodFile> findByShipmentIdOrderByCreatedAt(UUID shipmentId);
}

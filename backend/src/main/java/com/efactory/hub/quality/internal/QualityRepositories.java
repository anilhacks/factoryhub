package com.efactory.hub.quality.internal;

import com.efactory.hub.quality.HoldPoint;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface QapRepository extends JpaRepository<Qap, UUID> {

    Optional<Qap> findByOrderId(UUID orderId);
}

interface QapHoldPointRepository extends JpaRepository<QapHoldPoint, UUID> {

    List<QapHoldPoint> findByQapIdOrderByKind(UUID qapId);

    void deleteByQapId(UUID qapId);
}

interface CtqParameterRepository extends JpaRepository<CtqParameter, UUID> {

    List<CtqParameter> findByQapIdOrderByPosition(UUID qapId);

    void deleteByQapId(UUID qapId);
}

interface InspectionRepository extends JpaRepository<Inspection, UUID> {

    List<Inspection> findByOrderIdOrderByCreatedAt(UUID orderId);

    List<Inspection> findByVendorPoIdOrderByCreatedAt(UUID vendorPoId);

    List<Inspection> findByVendorPoIdAndHoldPointOrderByAttemptDesc(UUID vendorPoId, HoldPoint holdPoint);

    List<Inspection> findByStatusInOrderByCreatedAt(Collection<Inspection.Status> statuses);
}

interface InspectionMeasurementRepository extends JpaRepository<InspectionMeasurement, UUID> {

    List<InspectionMeasurement> findByInspectionIdInOrderByPosition(Collection<UUID> inspectionIds);
}

interface InspectionFileRepository extends JpaRepository<InspectionFile, UUID> {

    List<InspectionFile> findByInspectionIdIn(Collection<UUID> inspectionIds);
}

interface NcrRepository extends JpaRepository<Ncr, UUID> {

    List<Ncr> findByOrderIdOrderByCreatedAt(UUID orderId);

    List<Ncr> findByVendorPoIdOrderByCreatedAt(UUID vendorPoId);

    Optional<Ncr> findByInspectionId(UUID inspectionId);

    Optional<Ncr> findByReinspectionId(UUID reinspectionId);

    List<Ncr> findByStatusIn(Collection<Ncr.Status> statuses);
}

interface QcDocumentRepository extends JpaRepository<QcDocument, UUID> {

    List<QcDocument> findByOrderIdOrderByCreatedAt(UUID orderId);

    List<QcDocument> findByVendorPoIdOrderByCreatedAt(UUID vendorPoId);
}

interface QcPackRepository extends JpaRepository<QcPack, UUID> {

    Optional<QcPack> findByOrderId(UUID orderId);
}

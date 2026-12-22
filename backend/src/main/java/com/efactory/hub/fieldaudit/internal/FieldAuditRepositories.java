package com.efactory.hub.fieldaudit.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface ChecklistItemRepository extends JpaRepository<ChecklistItem, UUID> {

    List<ChecklistItem> findByKindOrderBySortOrderAscNameAsc(ChecklistItem.Kind kind);

    boolean existsByCode(String code);
}

interface AuditRepository extends JpaRepository<Audit, UUID> {

    List<Audit> findByVendorIdOrderByScheduledForDesc(UUID vendorId);

    List<Audit> findByScheduledForBetweenOrderByScheduledFor(Instant from, Instant to);

    List<Audit> findByAuditorUserIdAndStatusAndScheduledForBetween(UUID auditorUserId, Audit.Status status,
            Instant from, Instant to);

    Optional<Audit> findFirstByVendorIdAndKindAndStatusOrderByScheduledForDesc(UUID vendorId, Audit.Kind kind,
            Audit.Status status);

    Optional<Audit> findFirstByVendorIdAndKindOrderByScheduledForDesc(UUID vendorId, Audit.Kind kind);
}

interface AuditScoreRepository extends JpaRepository<AuditScore, UUID> {

    List<AuditScore> findByAuditId(UUID auditId);

    Optional<AuditScore> findByAuditIdAndItemId(UUID auditId, UUID itemId);
}

interface EvidencePhotoRepository extends JpaRepository<EvidencePhoto, UUID> {

    List<EvidencePhoto> findByAuditIdOrderByTakenAt(UUID auditId);
}

interface MachineCheckRepository extends JpaRepository<MachineCheck, UUID> {

    List<MachineCheck> findByAuditIdOrderByCreatedAt(UUID auditId);

    Optional<MachineCheck> findByAuditIdAndMachineId(UUID auditId, UUID machineId);

    @Query("""
            select m from MachineCheck m, Audit a where a.id = m.auditId and a.outcome = 'APPROVED'
              and m.calibrationDue is not null and m.calibrationDue <= :by and m.dueRemindedAt is null""")
    List<MachineCheck> findCalibrationDueBy(LocalDate by);
}

interface CertificateRepository extends JpaRepository<Certificate, UUID> {

    List<Certificate> findByAuditIdOrderByCreatedAt(UUID auditId);

    @Query("""
            select c from Certificate c, Audit a where a.id = c.auditId and a.outcome = 'APPROVED'
              and c.expiresOn is not null and c.expiresOn <= :by and c.dueRemindedAt is null""")
    List<Certificate> findExpiringBy(LocalDate by);
}

interface SampleJobRepository extends JpaRepository<SampleJob, UUID> {

    Optional<SampleJob> findByAuditId(UUID auditId);
}

interface CapaRepository extends JpaRepository<Capa, UUID> {

    Optional<Capa> findByAuditId(UUID auditId);

    List<Capa> findByVendorIdAndStatus(UUID vendorId, Capa.Status status);

    List<Capa> findByStatusAndDueOnLessThanEqualAndRemindedAtIsNull(Capa.Status status, LocalDate by);

    List<Capa> findByVendorIdInAndStatus(Collection<UUID> vendorIds, Capa.Status status);
}

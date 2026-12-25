package com.efactory.hub.rfq.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Repositories of the RFQ & engineering module. */
final class RfqRepositories {

    private RfqRepositories() {
    }
}

interface RfqRepository extends JpaRepository<Rfq, UUID> {

    List<Rfq> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);

    /** Unlinked Sales enquiries still before engineering, to link when their client registers. */
    @Query("select r from Rfq r where r.customerId is null and r.status in :statuses")
    List<Rfq> findUnlinked(@Param("statuses") Collection<RfqStatus> statuses);

    long countByEngineerUserIdAndStatusIn(UUID engineerUserId, Collection<RfqStatus> statuses);

    /**
     * Back office list (FR-SR-01 style search): Lead Number, title, company, GSTIN and contact. {@code mine}
     * keeps RFQs where the user is the engineer or the Sales owner. DRAFTs are the customer's own business.
     */
    @Query("""
            select r from Rfq r
            where r.status <> com.efactory.hub.rfq.internal.RfqStatus.DRAFT
              and (:status is null or r.status = :status)
              and (:mine is null or r.engineerUserId = :mine or r.salesOwnerId = :mine)
              and (:pattern is null
                or lower(coalesce(r.leadNumber, '')) like :pattern escape '\\'
                or lower(r.title) like :pattern escape '\\'
                or lower(r.companyName) like :pattern escape '\\'
                or lower(coalesce(r.gstin, '')) like :pattern escape '\\'
                or lower(coalesce(r.contactName, '')) like :pattern escape '\\'
                or lower(coalesce(r.contactEmail, '')) like :pattern escape '\\'
                or (:digits is not null and coalesce(r.contactMobile, '') like :digits))
            order by r.createdAt desc""")
    List<Rfq> search(@Param("status") RfqStatus status, @Param("mine") UUID mine, @Param("pattern") String pattern,
            @Param("digits") String digits);
}

interface PartRepository extends JpaRepository<Part, UUID> {

    List<Part> findByRfqIdOrderByPosition(UUID rfqId);

    Optional<Part> findByIdAndRfqId(UUID id, UUID rfqId);

    long countByRfqId(UUID rfqId);
}

interface PartRevisionRepository extends JpaRepository<PartRevision, UUID> {

    List<PartRevision> findByPartIdOrderByRevisionDesc(UUID partId);

    Optional<PartRevision> findByPartIdAndRevision(UUID partId, int revision);
}

interface RevisionFileRepository extends JpaRepository<RevisionFile, UUID> {

    List<RevisionFile> findByRevisionIdOrderByAddedAt(UUID revisionId);

    List<RevisionFile> findByRevisionIdIn(Collection<UUID> revisionIds);

    boolean existsByFileId(UUID fileId);
}

interface RfqStatusHistoryRepository extends JpaRepository<RfqStatusHistory, UUID> {

    List<RfqStatusHistory> findByRfqIdOrderByChangedAtDesc(UUID rfqId);
}

interface PartReviewRepository extends JpaRepository<PartReview, UUID> {

    Optional<PartReview> findByPartId(UUID partId);

    List<PartReview> findByPartIdIn(Collection<UUID> partIds);
}

interface RfqQueryRepository extends JpaRepository<RfqQuery, UUID> {

    List<RfqQuery> findByRfqIdOrderByRaisedAtDesc(UUID rfqId);

    Optional<RfqQuery> findByIdAndRfqId(UUID id, UUID rfqId);

    long countByRfqIdAndStatus(UUID rfqId, RfqQuery.Status status);

    /** Queries on RFQs assigned to each engineer, for the metrics (ST-16.3). */
    @Query("""
            select q, r.engineerUserId from RfqQuery q, Rfq r
            where r.id = q.rfqId and r.engineerUserId is not null""")
    List<Object[]> findWithEngineer();
}

interface RfqQueryMessageRepository extends JpaRepository<RfqQueryMessage, UUID> {

    List<RfqQueryMessage> findByQueryIdInOrderBySentAt(Collection<UUID> queryIds);

    boolean existsByQueryIdInAndAttachmentFileId(Collection<UUID> queryIds, UUID attachmentFileId);
}

package com.efactory.hub.quotation.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Repositories of customer quotations (EP-18). */
final class CustomerQuoteRepositories {

    private CustomerQuoteRepositories() {
    }
}

interface QuotationRepository extends JpaRepository<Quotation, UUID> {

    List<Quotation> findByRfqIdOrderByRevisionDescCreatedAtDesc(UUID rfqId);

    Optional<Quotation> findByIdAndRfqId(UUID id, UUID rfqId);

    /** Sent quotations whose validity ends between the two dates and whose client was not yet reminded. */
    @Query("""
            select q from Quotation q where q.status = com.efactory.hub.quotation.internal.Quotation.Status.SENT
            and q.validUntil between :from and :to and q.expiryRemindedAt is null""")
    List<Quotation> findToRemind(@Param("from") LocalDate from, @Param("to") LocalDate to);

    List<Quotation> findByRfqIdAndStatusIn(UUID rfqId, Collection<Quotation.Status> statuses);

    /** Every version, newest revision first per RFQ, for the back-office list (one row per enquiry). */
    List<Quotation> findAllByOrderByRfqIdAscRevisionDescCreatedAtDesc();
}

interface QuotationLineRepository extends JpaRepository<QuotationLine, UUID> {

    List<QuotationLine> findByQuotationIdOrderByPosition(UUID quotationId);

    List<QuotationLine> findByQuotationIdInOrderByPosition(Collection<UUID> quotationIds);

    @Modifying
    @Query("delete from QuotationLine l where l.quotationId = :quotationId")
    void deleteByQuotationId(@Param("quotationId") UUID quotationId);
}

interface LostReasonRepository extends JpaRepository<LostReason, UUID> {

    List<LostReason> findAllByOrderBySortOrderAscNameAsc();

    Optional<LostReason> findByCode(String code);
}

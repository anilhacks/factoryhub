package com.efactory.hub.quotation.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Repositories of the Quotation module. */
final class QuotationRepositories {

    private QuotationRepositories() {
    }
}

interface VendorInviteRepository extends JpaRepository<VendorInvite, UUID> {

    List<VendorInvite> findByRfqIdOrderByInvitedAt(UUID rfqId);

    Optional<VendorInvite> findByRfqIdAndVendorId(UUID rfqId, UUID vendorId);

    Optional<VendorInvite> findByIdAndRfqId(UUID id, UUID rfqId);

    List<VendorInvite> findByVendorIdOrderByInvitedAtDesc(UUID vendorId);

    /** Invites still waiting for a quote whose due date falls in the window, not yet reminded (D-48). */
    @Query("""
            select i from VendorInvite i
            where i.status = com.efactory.hub.quotation.internal.VendorInvite.Status.INVITED
              and i.remindedAt is null and i.dueAt > :from and i.dueAt <= :to""")
    List<VendorInvite> findToRemind(@Param("from") Instant from, @Param("to") Instant to);
}

interface VendorQuoteRepository extends JpaRepository<VendorQuote, UUID> {

    Optional<VendorQuote> findByInviteId(UUID inviteId);

    List<VendorQuote> findByInviteIdIn(Collection<UUID> inviteIds);
}

interface VendorQuoteLineRepository extends JpaRepository<VendorQuoteLine, UUID> {

    List<VendorQuoteLine> findByQuoteIdIn(Collection<UUID> quoteIds);

    @Modifying
    @Query("delete from VendorQuoteLine l where l.quoteId = :quoteId")
    void deleteByQuoteId(@Param("quoteId") UUID quoteId);
}

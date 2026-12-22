package com.efactory.hub.customer.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

interface AgreementRepository extends JpaRepository<Agreement, UUID> {

    List<Agreement> findByCustomerIdOrderByKindAscRevisionDesc(UUID customerId);

    @Query("select a from Agreement a where a.status = com.efactory.hub.customer.internal.Agreement.Status.VERIFIED"
            + " and a.validUntil <= :before and a.renewalRemindedAt is null")
    List<Agreement> findVerifiedEndingBeforeNotReminded(LocalDate before);

    @Query("select a from Agreement a where a.status = com.efactory.hub.customer.internal.Agreement.Status.VERIFIED"
            + " and a.validUntil <= :today")
    List<Agreement> findVerifiedEnded(LocalDate today);
}

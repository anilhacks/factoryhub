package com.efactory.hub.vendor.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

interface VendorAgreementRepository extends JpaRepository<VendorAgreement, UUID> {

    List<VendorAgreement> findByVendorIdOrderByKindAscRevisionDesc(UUID vendorId);

    @Query("select a from VendorAgreement a where a.status in ("
            + "com.efactory.hub.vendor.internal.VendorAgreement.Status.SENT,"
            + " com.efactory.hub.vendor.internal.VendorAgreement.Status.REJECTED)")
    List<VendorAgreement> findAwaitingSignature();

    @Query("select a from VendorAgreement a where a.status = com.efactory.hub.vendor.internal.VendorAgreement.Status.VERIFIED"
            + " and a.validUntil <= :before and a.renewalRemindedAt is null")
    List<VendorAgreement> findVerifiedEndingBeforeNotReminded(LocalDate before);

    @Query("select a from VendorAgreement a where a.status = com.efactory.hub.vendor.internal.VendorAgreement.Status.VERIFIED"
            + " and a.validUntil <= :today")
    List<VendorAgreement> findVerifiedEnded(LocalDate today);
}

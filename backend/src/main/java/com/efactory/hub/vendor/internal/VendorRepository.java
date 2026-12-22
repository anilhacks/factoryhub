package com.efactory.hub.vendor.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VendorRepository extends JpaRepository<Vendor, UUID> {

    Optional<Vendor> findByGstin(String gstin);

    @Query("select v from Vendor v where v.companyNameKey = ?1")
    List<Vendor> findByCompanyNameKey(String companyNameKey);

    @Query("""
            select v from Vendor v where v.id in
            (select k.vendorId from VendorContact k where k.mobile = ?1)""")
    List<Vendor> findByContactMobile(String mobile);

    List<Vendor> findAllByOrderByCreatedAtDesc();

    List<Vendor> findByStatusOrderByCreatedAtDesc(VendorStatus status);
}

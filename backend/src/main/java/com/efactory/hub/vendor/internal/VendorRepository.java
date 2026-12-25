package com.efactory.hub.vendor.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    List<Vendor> findByStatusIn(java.util.Collection<VendorStatus> statuses);

    /**
     * Free-text search (FR-SR-01): company and legal name, vendor ID, GSTIN, PAN, Udyam number, factory
     * location and address, and contact name, email and mobile. Bank details are never searched.
     */
    @Query("""
            select v from Vendor v
            where (:status is null or v.status = :status)
              and (lower(v.companyName) like :pattern escape '\\'
                or lower(coalesce(v.legalName, '')) like :pattern escape '\\'
                or lower(coalesce(v.vendorNumber, '')) like :pattern escape '\\'
                or lower(coalesce(v.gstin, '')) like :pattern escape '\\'
                or lower(coalesce(v.pan, '')) like :pattern escape '\\'
                or lower(coalesce(v.udyamNumber, '')) like :pattern escape '\\'
                or lower(coalesce(v.factoryLocation, '')) like :pattern escape '\\'
                or lower(coalesce(v.factoryAddress, '')) like :pattern escape '\\'
                or lower(coalesce(v.factoryCity, '')) like :pattern escape '\\'
                or lower(coalesce(v.factoryState, '')) like :pattern escape '\\'
                or coalesce(v.factoryPincode, '') like :pattern escape '\\'
                or v.id in (select k.vendorId from VendorContact k
                    where lower(coalesce(k.name, '')) like :pattern escape '\\'
                       or lower(coalesce(k.email, '')) like :pattern escape '\\'
                       or (:digits is not null and coalesce(k.mobile, '') like :digits)))
            order by v.createdAt desc""")
    List<Vendor> search(@Param("status") VendorStatus status, @Param("pattern") String pattern,
            @Param("digits") String digits);
}

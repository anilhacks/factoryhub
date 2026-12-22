package com.efactory.hub.vendor.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface VendorContactRepository extends JpaRepository<VendorContact, UUID> {

    java.util.List<VendorContact> findByVendorIdOrderByPrimaryDescNameAsc(UUID vendorId);
}

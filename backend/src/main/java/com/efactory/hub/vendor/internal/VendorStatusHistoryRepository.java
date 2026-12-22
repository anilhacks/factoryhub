package com.efactory.hub.vendor.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface VendorStatusHistoryRepository extends JpaRepository<VendorStatusHistory, UUID> {

    java.util.List<VendorStatusHistory> findByVendorIdOrderByChangedAtDesc(UUID vendorId);
}

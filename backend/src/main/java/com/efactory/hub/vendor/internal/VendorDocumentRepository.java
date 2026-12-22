package com.efactory.hub.vendor.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VendorDocumentRepository extends JpaRepository<VendorDocument, UUID> {

    List<VendorDocument> findByVendorId(UUID vendorId);

    Optional<VendorDocument> findByVendorIdAndRequirementCode(UUID vendorId, String requirementCode);
}

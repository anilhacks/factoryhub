package com.efactory.hub.customer.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface KycDocumentRepository extends JpaRepository<KycDocument, UUID> {

    List<KycDocument> findByCustomerId(UUID customerId);

    Optional<KycDocument> findByCustomerIdAndRequirementCode(UUID customerId, String requirementCode);
}

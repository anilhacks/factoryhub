package com.efactory.hub.customer.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface KycRequirementRepository extends JpaRepository<KycRequirement, UUID> {

    List<KycRequirement> findAllByOrderBySortOrderAscNameAsc();

    List<KycRequirement> findByActiveTrueOrderBySortOrderAscNameAsc();

    Optional<KycRequirement> findByCode(String code);
}

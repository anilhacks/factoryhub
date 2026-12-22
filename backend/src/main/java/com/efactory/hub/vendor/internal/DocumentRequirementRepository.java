package com.efactory.hub.vendor.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentRequirementRepository extends JpaRepository<DocumentRequirement, UUID> {

    List<DocumentRequirement> findAllByOrderBySortOrderAscNameAsc();

    List<DocumentRequirement> findByActiveTrueOrderBySortOrderAscNameAsc();

    Optional<DocumentRequirement> findByCode(String code);
}

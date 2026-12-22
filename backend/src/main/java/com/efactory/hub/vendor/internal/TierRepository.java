package com.efactory.hub.vendor.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TierRepository extends JpaRepository<Tier, UUID> {

    List<Tier> findAllByOrderBySortOrderAscNameAsc();

    Optional<Tier> findByCode(String code);
}

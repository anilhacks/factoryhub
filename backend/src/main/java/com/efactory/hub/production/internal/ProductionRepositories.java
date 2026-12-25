package com.efactory.hub.production.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface StagePlanRepository extends JpaRepository<StagePlan, UUID> {

    List<StagePlan> findByVendorPoId(UUID vendorPoId);
}

interface StageUpdateRepository extends JpaRepository<StageUpdate, UUID> {

    List<StageUpdate> findByVendorPoIdOrderByCreatedAtDesc(UUID vendorPoId);
}

package com.efactory.hub.vendor.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface RateCardRepository extends JpaRepository<RateCard, UUID> {

    Optional<RateCard> findByVendorId(UUID vendorId);
}

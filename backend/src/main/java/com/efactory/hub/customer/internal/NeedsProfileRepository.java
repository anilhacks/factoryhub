package com.efactory.hub.customer.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface NeedsProfileRepository extends JpaRepository<NeedsProfile, UUID> {

    Optional<NeedsProfile> findByCustomerId(UUID customerId);
}

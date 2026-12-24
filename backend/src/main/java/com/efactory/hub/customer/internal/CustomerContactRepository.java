package com.efactory.hub.customer.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CustomerContactRepository extends JpaRepository<CustomerContact, UUID> {

    java.util.List<CustomerContact> findByCustomerIdOrderByPrimaryDescNameAsc(UUID customerId);

    java.util.List<CustomerContact> findByEmailIgnoreCase(String email);
}

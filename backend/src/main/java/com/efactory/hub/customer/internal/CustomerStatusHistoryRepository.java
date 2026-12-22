package com.efactory.hub.customer.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CustomerStatusHistoryRepository extends JpaRepository<CustomerStatusHistory, UUID> {

    java.util.List<CustomerStatusHistory> findByCustomerIdOrderByChangedAtDesc(UUID customerId);
}

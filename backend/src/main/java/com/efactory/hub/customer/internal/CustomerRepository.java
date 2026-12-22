package com.efactory.hub.customer.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface CustomerRepository extends JpaRepository<Customer, UUID> {

    @Query("select c from Customer c where c.companyNameKey = ?1")
    List<Customer> findByCompanyNameKey(String companyNameKey);

    @Query("""
            select c from Customer c where c.id in
            (select k.customerId from CustomerContact k where k.mobile = ?1)""")
    List<Customer> findByContactMobile(String mobile);

    List<Customer> findAllByOrderByCreatedAtDesc();

    List<Customer> findByStatusOrderByCreatedAtDesc(CustomerStatus status);

    /** Current load of a relationship manager, for automatic assignment (FR-CO-05). */
    long countByRmUserIdAndStatusNotIn(UUID rmUserId, java.util.Collection<CustomerStatus> statuses);

    /** Current load of a technical sales engineer. */
    long countByEngineerUserIdAndStatusNotIn(UUID engineerUserId, java.util.Collection<CustomerStatus> statuses);
}

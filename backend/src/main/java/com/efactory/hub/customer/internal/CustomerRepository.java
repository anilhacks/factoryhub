package com.efactory.hub.customer.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    java.util.Optional<Customer> findFirstByGstinIgnoreCase(String gstin);

    List<Customer> findByStatusOrderByCreatedAtDesc(CustomerStatus status);

    /**
     * Free-text search (FR-SR-01): company and legal name, Lead Number, Customer ID, GSTIN, PAN, CIN, location,
     * industry, and contact name, email and mobile. Bank details are never searched.
     */
    @Query("""
            select c from Customer c
            where (:status is null or c.status = :status)
              and (lower(c.companyName) like :pattern escape '\\'
                or lower(coalesce(c.legalName, '')) like :pattern escape '\\'
                or lower(coalesce(c.leadNumber, '')) like :pattern escape '\\'
                or lower(coalesce(c.customerNumber, '')) like :pattern escape '\\'
                or lower(coalesce(c.gstin, '')) like :pattern escape '\\'
                or lower(coalesce(c.pan, '')) like :pattern escape '\\'
                or lower(coalesce(c.cin, '')) like :pattern escape '\\'
                or lower(coalesce(c.location, '')) like :pattern escape '\\'
                or lower(coalesce(c.primaryIndustry, '')) like :pattern escape '\\'
                or c.id in (select k.customerId from CustomerContact k
                    where lower(coalesce(k.name, '')) like :pattern escape '\\'
                       or lower(coalesce(k.email, '')) like :pattern escape '\\'
                       or (:digits is not null and coalesce(k.mobile, '') like :digits)))
            order by c.createdAt desc""")
    List<Customer> search(@Param("status") CustomerStatus status, @Param("pattern") String pattern,
            @Param("digits") String digits);

    /** Current load of a relationship manager, for automatic assignment (FR-CO-05). */
    long countByRmUserIdAndStatusNotIn(UUID rmUserId, java.util.Collection<CustomerStatus> statuses);

    /** Current load of a technical sales engineer. */
    long countByEngineerUserIdAndStatusNotIn(UUID engineerUserId, java.util.Collection<CustomerStatus> statuses);
}

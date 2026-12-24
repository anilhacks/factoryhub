package com.efactory.hub.customer.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** A person at a customer company; the primary contact registered the company. */
@Entity
@Table(name = "customer_contact", schema = "customer")
public class CustomerContact extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String mobile;

    @Column(name = "is_primary", nullable = false)
    private boolean primary;

    private UUID userId;

    protected CustomerContact() {
    }

    public CustomerContact(UUID customerId, String name, String email, String mobile, boolean primary) {
        this.customerId = customerId;
        this.name = name;
        this.email = email;
        this.mobile = mobile;
        this.primary = primary;
    }

    public void linkUser(UUID userId) {
        this.userId = userId;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getMobile() {
        return mobile;
    }

    public boolean isPrimary() {
        return primary;
    }

    public UUID getUserId() {
        return userId;
    }
}

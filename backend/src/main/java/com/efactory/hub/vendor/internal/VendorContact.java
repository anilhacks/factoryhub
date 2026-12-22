package com.efactory.hub.vendor.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** A person at a vendor company; the primary contact registered the company. */
@Entity
@Table(name = "vendor_contact", schema = "vendor")
public class VendorContact extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID vendorId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String mobile;

    @Column(name = "is_primary", nullable = false)
    private boolean primary;

    private UUID userId;
    private String designation;

    protected VendorContact() {
    }

    public VendorContact(UUID vendorId, String name, String email, String mobile, boolean primary) {
        this.vendorId = vendorId;
        this.name = name;
        this.email = email;
        this.mobile = mobile;
        this.primary = primary;
    }

    public VendorContact withDesignation(String designation) {
        this.designation = designation;
        return this;
    }

    public void linkUser(UUID userId) {
        this.userId = userId;
    }

    public UUID getVendorId() {
        return vendorId;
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

    public String getDesignation() {
        return designation;
    }

    public UUID getUserId() {
        return userId;
    }
}

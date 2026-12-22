package com.efactory.hub.customer.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/** A registered, office or factory address of a customer (FR-CO-02). */
@Entity
@Table(name = "customer_address", schema = "customer")
public class CustomerAddress extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    @Column(nullable = false)
    private String kind;

    @Column(nullable = false)
    private String addressLine;

    @Column(nullable = false)
    private String city;

    @Column(nullable = false)
    private String state;

    @Column(nullable = false)
    private String pincode;

    @Column(nullable = false)
    private int sortOrder;

    protected CustomerAddress() {
    }

    public CustomerAddress(UUID customerId, String kind, String addressLine, String city, String state,
            String pincode, int sortOrder) {
        this.customerId = customerId;
        this.kind = kind;
        this.addressLine = addressLine;
        this.city = city;
        this.state = state;
        this.pincode = pincode;
        this.sortOrder = sortOrder;
    }

    public String getKind() {
        return kind;
    }

    public String getAddressLine() {
        return addressLine;
    }

    public String getCity() {
        return city;
    }

    public String getState() {
        return state;
    }

    public String getPincode() {
        return pincode;
    }
}

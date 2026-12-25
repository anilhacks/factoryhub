package com.efactory.hub.logistics.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The shipment of an order (ST-24.3 to ST-24.5, D-70): booked once every dispatch gate passes; FACTORY_HUB scope
 * delivers to the client's works, CLIENT scope to the Hub pick-up point for the client to collect.
 */
@Entity
@Table(name = "shipment", schema = "logistics")
class Shipment extends AuditedEntity {

    enum Status { BOOKED, PICKED_UP, IN_TRANSIT, READY_FOR_COLLECTION, DELIVERED }

    enum Scope { FACTORY_HUB, CLIENT }

    @Column(nullable = false, updatable = false)
    private UUID orderId;

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Scope scope;

    @Column(nullable = false)
    private String partnerName;

    private String docketNumber;
    private String ewayBillNumber;

    @Column(nullable = false)
    private String deliveryAddress;

    @Column(nullable = false, updatable = false)
    private LocalDate pickupOn;

    @Column(nullable = false, updatable = false)
    private int transitDays;

    @Column(nullable = false, updatable = false)
    private int bufferDays;

    @Column(nullable = false)
    private LocalDate eta;

    private Instant deliveredAt;
    private String recipientName;
    private String grnNumber;
    private String podNote;

    protected Shipment() {
    }

    Shipment(UUID orderId, UUID customerId, Scope scope, String partnerName, String docketNumber,
            String ewayBillNumber, String deliveryAddress, LocalDate pickupOn, int transitDays, int bufferDays) {
        this.orderId = orderId;
        this.customerId = customerId;
        this.status = Status.BOOKED;
        this.scope = scope;
        this.partnerName = partnerName;
        this.docketNumber = docketNumber;
        this.ewayBillNumber = ewayBillNumber;
        this.deliveryAddress = deliveryAddress;
        this.pickupOn = pickupOn;
        this.transitDays = transitDays;
        this.bufferDays = bufferDays;
        this.eta = pickupOn.plusDays(transitDays + (long) bufferDays);
    }

    void update(Status status, LocalDate eta, String docketNumber, String ewayBillNumber) {
        this.status = status;
        this.eta = eta;
        this.docketNumber = docketNumber;
        this.ewayBillNumber = ewayBillNumber;
    }

    void delivered(Instant at, String recipientName, String grnNumber, String note) {
        this.status = Status.DELIVERED;
        this.deliveredAt = at;
        this.recipientName = recipientName;
        this.grnNumber = grnNumber;
        this.podNote = note;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("orderId", orderId);
        view.put("status", status);
        view.put("scope", scope);
        view.put("partnerName", partnerName);
        view.put("docketNumber", docketNumber);
        view.put("ewayBillNumber", ewayBillNumber);
        view.put("deliveryAddress", deliveryAddress);
        view.put("pickupOn", pickupOn);
        view.put("transitDays", transitDays);
        view.put("bufferDays", bufferDays);
        view.put("eta", eta);
        view.put("deliveredAt", deliveredAt);
        view.put("recipientName", recipientName);
        view.put("grnNumber", grnNumber);
        view.put("podNote", podNote);
        return view;
    }

    UUID getOrderId() { return orderId; }
    UUID getCustomerId() { return customerId; }
    Status getStatus() { return status; }
    Scope getScope() { return scope; }
    String getPartnerName() { return partnerName; }
    String getDocketNumber() { return docketNumber; }
    String getEwayBillNumber() { return ewayBillNumber; }
    String getDeliveryAddress() { return deliveryAddress; }
    LocalDate getPickupOn() { return pickupOn; }
    int getTransitDays() { return transitDays; }
    int getBufferDays() { return bufferDays; }
    LocalDate getEta() { return eta; }
    Instant getDeliveredAt() { return deliveredAt; }
    String getRecipientName() { return recipientName; }
    String getGrnNumber() { return grnNumber; }
    String getPodNote() { return podNote; }
}

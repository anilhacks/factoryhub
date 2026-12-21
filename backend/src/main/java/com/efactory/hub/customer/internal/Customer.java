package com.efactory.hub.customer.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import com.efactory.hub.shared.text.Normalise;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** A customer company; it starts as a Lead with a Lead Number (ST-05.3, D-18). */
@Entity
@Table(name = "customer", schema = "customer")
public class Customer extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private String leadNumber;

    @Column(nullable = false)
    private String companyName;

    @Column(nullable = false)
    private String companyNameKey;

    @Column(nullable = false)
    private String primaryIndustry;

    @Column(nullable = false)
    private String location;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CustomerStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private CompanySource source;

    private UUID invitedBy;
    private boolean duplicateFlag;
    private String duplicateReason;

    protected Customer() {
    }

    public Customer(String leadNumber, String companyName, String primaryIndustry, String location,
            CompanySource source, UUID invitedBy) {
        this.leadNumber = leadNumber;
        this.companyName = companyName;
        this.companyNameKey = Normalise.companyKey(companyName);
        this.primaryIndustry = primaryIndustry;
        this.location = location;
        this.status = CustomerStatus.LEAD;
        this.source = source;
        this.invitedBy = invitedBy;
    }

    public void flagPossibleDuplicate(String reason) {
        this.duplicateFlag = true;
        this.duplicateReason = reason;
    }

    public Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("leadNumber", leadNumber);
        view.put("companyName", companyName);
        view.put("primaryIndustry", primaryIndustry);
        view.put("location", location);
        view.put("status", status);
        view.put("source", source);
        view.put("invitedBy", invitedBy);
        view.put("duplicateFlag", duplicateFlag);
        view.put("duplicateReason", duplicateReason);
        return view;
    }

    public String getLeadNumber() {
        return leadNumber;
    }

    public String getCompanyName() {
        return companyName;
    }

    public CustomerStatus getStatus() {
        return status;
    }

    public UUID getInvitedBy() {
        return invitedBy;
    }

    public boolean isDuplicateFlag() {
        return duplicateFlag;
    }
}

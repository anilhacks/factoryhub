package com.efactory.hub.vendor.internal;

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

/** A vendor company. Registration records basic details only (D-17); the full application follows. */
@Entity
@Table(name = "vendor", schema = "vendor")
public class Vendor extends AuditedEntity {

    @Column(nullable = false)
    private String companyName;

    @Column(nullable = false)
    private String companyNameKey;

    @Column(nullable = false)
    private String gstin;

    @Column(nullable = false)
    private String factoryLocation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private VendorStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private CompanySource source;

    private UUID invitedBy;
    private boolean duplicateFlag;
    private String duplicateReason;

    protected Vendor() {
    }

    public Vendor(String companyName, String gstin, String factoryLocation, CompanySource source, UUID invitedBy) {
        this.companyName = companyName;
        this.companyNameKey = Normalise.companyKey(companyName);
        this.gstin = gstin;
        this.factoryLocation = factoryLocation;
        this.status = VendorStatus.APPLIED;
        this.source = source;
        this.invitedBy = invitedBy;
    }

    public void flagPossibleDuplicate(String reason) {
        this.duplicateFlag = true;
        this.duplicateReason = reason;
    }

    public Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("companyName", companyName);
        view.put("gstin", gstin);
        view.put("factoryLocation", factoryLocation);
        view.put("status", status);
        view.put("source", source);
        view.put("invitedBy", invitedBy);
        view.put("duplicateFlag", duplicateFlag);
        view.put("duplicateReason", duplicateReason);
        return view;
    }

    public String getCompanyName() {
        return companyName;
    }

    public String getGstin() {
        return gstin;
    }

    public VendorStatus getStatus() {
        return status;
    }

    public boolean isDuplicateFlag() {
        return duplicateFlag;
    }
}

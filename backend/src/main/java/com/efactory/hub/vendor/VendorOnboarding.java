package com.efactory.hub.vendor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * What other modules may read and do on a vendor during validation (EP-10, EP-11). The Field audit module
 * records audits and moves the vendor through the vendor-onboarding workflow with {@link #move}; the
 * status, its history and the audit entry stay in this module.
 */
public interface VendorOnboarding {

    /** The vendor, or VENDOR_NOT_FOUND (404). */
    VendorSnapshot vendor(UUID vendorId);

    /** The machines the vendor declared, with the desk screener's view of each claim. */
    List<MachineSnapshot> machines(UUID vendorId);

    /**
     * Performs a vendor-onboarding action as the signed-in user (its permission and gates are checked) and
     * returns the new status.
     */
    String move(UUID vendorId, String action, String reason);

    /** Workflow actions the signed-in user may take on the vendor now. */
    List<String> availableActions(UUID vendorId);

    /** Stores what the technical audit found for each machine (FR-VO-09), for matching (FR-VO-16). */
    void recordMachineResults(UUID vendorId, List<MachineResult> results);

    /** Emails the vendor's admins after the transaction commits. */
    void tellVendor(UUID vendorId, String subject, String body);

    record VendorSnapshot(UUID id, String companyName, String legalName, String gstin, String pan,
            String factoryAddress, String factoryCity, String factoryState, String factoryPincode,
            String factoryLocation, String status, String statusName, String tierName, List<String> skills,
            String gstinCheckStatus, String panCheckStatus, Integer nameMatchScore, String screeningNote,
            Instant applicationSubmittedAt, Instant screenedAt, String vendorNumber, String label, String link) {
    }

    record MachineSnapshot(UUID id, String machineType, String make, String model, int quantity, String bedSize,
            String precision, String claimStatus, String claimNote) {
    }

    record MachineResult(UUID machineId, boolean verified, String precision, String calibrationStatus,
            LocalDate calibrationDue) {
    }
}

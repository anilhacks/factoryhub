package com.efactory.hub.vendor;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Vendors who may be sent RFQs (FR-OR-06, ST-17.1): status Active, Pilot order or Approved active vendor
 * (FR-WF-02), with their skills and the machines the technical audit verified. For factoryHub staff only:
 * the callers check the staff permission; nothing here may reach a customer.
 */
public interface VendorDirectory {

    /** Every vendor that may receive RFQs now, by Vendor ID. */
    List<VendorCandidate> eligibleForRfqs();

    /** The vendor's card whatever its status, or empty if there is no such vendor. */
    Optional<VendorCandidate> candidate(UUID vendorId);

    /** Active skill tags in the masters' order, for engineers to say what a part needs. */
    List<SkillChoice> skillTags();

    /** True while the vendor's status allows RFQs. */
    boolean mayReceiveRfqs(UUID vendorId);

    /**
     * The payment terms agreed on the vendor's rate card (ST-12.1), for its purchase orders (ST-20.2); empty if
     * none were recorded. Vendor payment follows these terms, independent of the client's payment.
     */
    Optional<PaymentTerms> paymentTerms(UUID vendorId);

    /**
     * @param days days after the invoice, if agreed
     * @param note further terms in words
     */
    record PaymentTerms(Integer days, String note) {
    }

    /**
     * @param skillCodes skill tag codes such as CNC or TURNING, for matching
     * @param skillNames the same skills by name, for showing
     * @param machines   only machines the technical audit verified (FR-VO-09)
     */
    @Schema(requiredProperties = {"id", "companyName", "status", "statusName", "eligible", "skillCodes", "skillNames",
            "machines"})
    record VendorCandidate(UUID id, String vendorNumber, String companyName, String city, String state, String status,
            String statusName, boolean eligible, String tierName, List<String> skillCodes, List<String> skillNames,
            List<VerifiedMachine> machines) {
    }

    @Schema(requiredProperties = {"code", "name"})
    record SkillChoice(String code, String name) {
    }

    @Schema(requiredProperties = {"machineType", "make", "quantity"})
    record VerifiedMachine(String machineType, String make, String model, int quantity, String bedSize,
            String precision) {
    }
}

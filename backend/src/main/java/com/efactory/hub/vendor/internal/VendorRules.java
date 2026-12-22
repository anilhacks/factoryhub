package com.efactory.hub.vendor.internal;

import com.efactory.hub.shared.verification.TaxIdFormats;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** What a vendor application needs (FR-VO-02) and what desk screening must settle (FR-VO-03). */
@Component
class VendorRules {

    static final Pattern IFSC = Pattern.compile("[A-Z]{4}0[A-Z0-9]{6}");
    static final Pattern UDYAM = Pattern.compile("UDYAM-[A-Z]{2}-[0-9]{2}-[0-9]{7}");
    static final Pattern PINCODE = Pattern.compile("[1-9][0-9]{5}");

    private final DocumentRequirementRepository requirements;
    private final VendorDocumentRepository documents;
    private final MachineRepository machines;
    private final JdbcTemplate jdbc;

    VendorRules(DocumentRequirementRepository requirements, VendorDocumentRepository documents,
            MachineRepository machines, JdbcTemplate jdbc) {
        this.requirements = requirements;
        this.documents = documents;
        this.machines = machines;
        this.jdbc = jdbc;
    }

    /** Items missing or wrong in the application; empty when it can be submitted. */
    List<String> missing(Vendor vendor) {
        List<String> missing = new ArrayList<>();
        if (blank(vendor.getLegalName())) {
            missing.add("Legal company name");
        }
        if (blank(vendor.getPan())) {
            missing.add("PAN");
        } else if (!TaxIdFormats.isValidPan(vendor.getPan())) {
            missing.add("A valid PAN");
        } else if (!TaxIdFormats.panOfGstin(vendor.getGstin()).equals(vendor.getPan())) {
            missing.add("PAN matching the PAN inside your GSTIN");
        }
        if (!blank(vendor.getUdyamNumber()) && !UDYAM.matcher(vendor.getUdyamNumber()).matches()) {
            missing.add("A valid Udyam number (UDYAM-XX-00-0000000)");
        }
        if (blank(vendor.getFactoryAddress()) || blank(vendor.getFactoryCity()) || blank(vendor.getFactoryState())) {
            missing.add("Factory address");
        }
        if (blank(vendor.getFactoryPincode()) || !PINCODE.matcher(vendor.getFactoryPincode()).matches()) {
            missing.add("Factory PIN code");
        }
        if (blank(vendor.getBankAccountName())) {
            missing.add("Bank account name");
        }
        if (blank(vendor.getBankAccountNumber())) {
            missing.add("Bank account number");
        }
        if (blank(vendor.getBankIfsc()) || !IFSC.matcher(vendor.getBankIfsc()).matches()) {
            missing.add("A valid IFSC");
        }
        if (machines.findByVendorIdOrderByCreatedAt(vendor.getId()).isEmpty()) {
            missing.add("At least one machine");
        }
        Map<String, VendorDocument> uploaded = documentsByCode(vendor.getId());
        requirements.findByActiveTrueOrderBySortOrderAscNameAsc().stream()
                .filter(requirement -> requirement.isMandatory() && !uploaded.containsKey(requirement.getCode()))
                .forEach(requirement -> missing.add(requirement.getName()));
        return missing;
    }

    /** What desk screening still has to settle before the vendor is Desk Screened. */
    List<String> screeningOpen(Vendor vendor) {
        List<String> open = new ArrayList<>();
        if (!"ACTIVE".equals(vendor.getGstinCheckStatus())) {
            open.add("GSTIN verified as active");
        }
        if (!"ACTIVE".equals(vendor.getPanCheckStatus())) {
            open.add("PAN verified as active");
        }
        machines.findByVendorIdOrderByCreatedAt(vendor.getId()).stream()
                .filter(machine -> !Machine.ACCEPTED.equals(machine.getClaimStatus()))
                .forEach(machine -> open.add("Machine claim accepted: " + machine.getMachineType() + " "
                        + machine.getMake()));
        if (skillIds(vendor.getId()).isEmpty()) {
            open.add("At least one core skill");
        }
        if (vendor.getTierId() == null) {
            open.add("Preliminary machining tier");
        }
        return open;
    }

    List<UUID> skillIds(UUID vendorId) {
        return jdbc.queryForList("select skill_tag_id from vendor.vendor_skill where vendor_id = ?", UUID.class,
                vendorId);
    }

    void replaceSkills(UUID vendorId, List<UUID> skillIds) {
        jdbc.update("delete from vendor.vendor_skill where vendor_id = ?", vendorId);
        skillIds.stream().distinct().forEach(skillId -> jdbc.update(
                "insert into vendor.vendor_skill (vendor_id, skill_tag_id) values (?, ?)", vendorId, skillId));
    }

    Map<String, VendorDocument> documentsByCode(UUID vendorId) {
        return documents.findByVendorId(vendorId).stream()
                .collect(Collectors.toMap(VendorDocument::getRequirementCode, Function.identity()));
    }

    static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}

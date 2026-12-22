package com.efactory.hub.customer.internal;

import com.efactory.hub.shared.verification.TaxIdFormats;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** What a KYC submission needs (FR-CO-02) and where the review stands (FR-CO-03). */
@Component
class KycRules {

    static final Pattern IFSC = Pattern.compile("[A-Z]{4}0[A-Z0-9]{6}");

    private final KycRequirementRepository requirements;
    private final KycDocumentRepository documents;
    private final CustomerAddressRepository addresses;

    KycRules(KycRequirementRepository requirements, KycDocumentRepository documents,
            CustomerAddressRepository addresses) {
        this.requirements = requirements;
        this.documents = documents;
        this.addresses = addresses;
    }

    /** Items still missing or wrong before the customer can submit; empty when complete. */
    List<String> missing(Customer customer) {
        List<String> missing = new ArrayList<>();
        if (blank(customer.getLegalName())) {
            missing.add("Legal company name");
        }
        if (blank(customer.getGstin())) {
            missing.add("GSTIN");
        } else if (!TaxIdFormats.isValidGstin(customer.getGstin())) {
            missing.add("A valid GSTIN");
        }
        if (blank(customer.getPan())) {
            missing.add("PAN");
        } else if (!TaxIdFormats.isValidPan(customer.getPan())) {
            missing.add("A valid PAN");
        } else if (!blank(customer.getGstin()) && TaxIdFormats.isValidGstin(customer.getGstin())
                && !TaxIdFormats.panOfGstin(customer.getGstin()).equals(customer.getPan())) {
            missing.add("PAN matching the PAN inside the GSTIN");
        }
        if (addresses.findByCustomerIdOrderBySortOrder(customer.getId()).isEmpty()) {
            missing.add("At least one address");
        }
        if (blank(customer.getBankAccountName())) {
            missing.add("Bank account name");
        }
        if (blank(customer.getBankAccountNumber())) {
            missing.add("Bank account number");
        }
        if (blank(customer.getBankIfsc()) || !IFSC.matcher(customer.getBankIfsc()).matches()) {
            missing.add("A valid IFSC");
        }
        Map<String, KycDocument> byCode = documentsByCode(customer.getId());
        for (KycRequirement requirement : requirements.findByActiveTrueOrderBySortOrderAscNameAsc()) {
            KycDocument document = byCode.get(requirement.getCode());
            if (requirement.isMandatory() && document == null) {
                missing.add(requirement.getName());
            } else if (document != null && KycDocument.REJECTED.equals(document.getStatus())) {
                missing.add(requirement.getName() + " (upload a corrected file)");
            }
        }
        return missing;
    }

    /** Documents still waiting for the reviewer's decision. */
    List<String> undecided(UUID customerId) {
        Map<String, String> names = requirements.findAllByOrderBySortOrderAscNameAsc().stream()
                .collect(Collectors.toMap(KycRequirement::getCode, KycRequirement::getName));
        return documents.findByCustomerId(customerId).stream()
                .filter(document -> KycDocument.UPLOADED.equals(document.getStatus()))
                .map(document -> names.getOrDefault(document.getRequirementCode(), document.getRequirementCode()))
                .toList();
    }

    List<KycDocument> rejected(UUID customerId) {
        return documents.findByCustomerId(customerId).stream()
                .filter(document -> KycDocument.REJECTED.equals(document.getStatus())).toList();
    }

    Map<String, KycDocument> documentsByCode(UUID customerId) {
        return documents.findByCustomerId(customerId).stream()
                .collect(Collectors.toMap(KycDocument::getRequirementCode, Function.identity()));
    }

    static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}

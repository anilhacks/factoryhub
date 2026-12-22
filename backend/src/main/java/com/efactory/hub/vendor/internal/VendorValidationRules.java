package com.efactory.hub.vendor.internal;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What commercials and activation still need (ST-12.1, ST-12.4) and which agreements are in force. */
@Component
class VendorValidationRules {

    /** Agreement dates are Indian calendar dates. */
    static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final VendorAgreementRepository agreements;
    private final RateCardRepository rateCards;
    private final RateCardLines lines;
    private final MachineRepository machines;

    VendorValidationRules(VendorAgreementRepository agreements, RateCardRepository rateCards, RateCardLines lines,
            MachineRepository machines) {
        this.agreements = agreements;
        this.rateCards = rateCards;
        this.lines = lines;
        this.machines = machines;
    }

    static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    /** The newest revision of each kind. */
    Map<VendorAgreement.Kind, VendorAgreement> current(UUID vendorId) {
        Map<VendorAgreement.Kind, VendorAgreement> current = new EnumMap<>(VendorAgreement.Kind.class);
        for (VendorAgreement agreement : agreements.findByVendorIdOrderByKindAscRevisionDesc(vendorId)) {
            current.putIfAbsent(agreement.getKind(), agreement);
        }
        return current;
    }

    /** The newest verified revision of each kind in force today; a renewal waiting for signature does not count. */
    Map<VendorAgreement.Kind, VendorAgreement> inForce(UUID vendorId) {
        LocalDate today = today();
        Map<VendorAgreement.Kind, VendorAgreement> found = new EnumMap<>(VendorAgreement.Kind.class);
        for (VendorAgreement agreement : agreements.findByVendorIdOrderByKindAscRevisionDesc(vendorId)) {
            if (agreement.inForce(today)) {
                found.putIfAbsent(agreement.getKind(), agreement);
            }
        }
        return found;
    }

    List<String> agreementsMissing(UUID vendorId) {
        Map<VendorAgreement.Kind, VendorAgreement> inForce = inForce(vendorId);
        List<String> missing = new ArrayList<>();
        for (VendorAgreement.Kind kind : VendorAgreement.Kind.values()) {
            if (!inForce.containsKey(kind)) {
                missing.add(kind.title() + " signed and verified");
            }
        }
        return missing;
    }

    /** What the rate card still needs before commercials can be agreed (ST-12.1). */
    List<String> rateCardMissing(UUID vendorId) {
        List<String> missing = new ArrayList<>();
        RateCard card = rateCards.findByVendorId(vendorId).orElse(null);
        if (card == null || lines.of(card.getId()).isEmpty()) {
            missing.add("At least one hourly machining rate");
        }
        if (card == null || card.getCapacityHoursPerMonth() == null) {
            missing.add("Capacity commitment (machine hours per month)");
        }
        if (card == null || card.getPaymentTermsDays() == null) {
            missing.add("Payment terms (days)");
        }
        return missing;
    }

    /** Everything activation needs that is not there yet (ST-12.4). */
    List<String> activationMissing(UUID vendorId) {
        List<String> missing = new ArrayList<>(rateCardMissing(vendorId));
        missing.addAll(agreementsMissing(vendorId));
        if (machines.findByVendorIdOrderByCreatedAt(vendorId).stream().noneMatch(Machine::isAuditVerified)) {
            missing.add("At least one machine verified in the technical audit");
        }
        return missing;
    }
}

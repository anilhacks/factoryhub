package com.efactory.hub.customer.internal;

import com.efactory.hub.workflow.GateResult;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What activation still needs (ST-08.4) and whether a customer may raise RFQs (ST-08.3, D-29). */
@Component
class AccountRules {

    /** Agreement dates are Indian calendar dates. */
    static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    /** Statuses from which RFQs may be raised, provided both agreements are in force (FR-WF-02). */
    static final Set<CustomerStatus> MAY_RAISE_RFQ = EnumSet.of(CustomerStatus.ACCOUNT_ACTIVE,
            CustomerStatus.FIRST_ORDER_IN_PROGRESS, CustomerStatus.ACTIVE_VERIFIED_PARTNER);

    private static final Set<CustomerStatus> BEFORE_KYC = EnumSet.of(CustomerStatus.LEAD,
            CustomerStatus.KYC_SUBMITTED, CustomerStatus.KYC_REJECTED);

    private final NeedsProfileRepository profiles;
    private final AgreementRepository agreements;

    AccountRules(NeedsProfileRepository profiles, AgreementRepository agreements) {
        this.profiles = profiles;
        this.agreements = agreements;
    }

    static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    boolean hasNeedsProfile(UUID customerId) {
        return profiles.findByCustomerId(customerId).map(profile -> !profile.processList().isEmpty()).orElse(false);
    }

    /** The newest revision of each kind. */
    Map<Agreement.Kind, Agreement> current(UUID customerId) {
        Map<Agreement.Kind, Agreement> current = new EnumMap<>(Agreement.Kind.class);
        for (Agreement agreement : agreements.findByCustomerIdOrderByKindAscRevisionDesc(customerId)) {
            current.putIfAbsent(agreement.getKind(), agreement);
        }
        return current;
    }

    /**
     * The agreement of each kind in force today, if any: the newest verified revision. A renewal still
     * waiting for its signature does not take the place of the revision in force.
     */
    Map<Agreement.Kind, Agreement> inForce(UUID customerId) {
        LocalDate today = today();
        Map<Agreement.Kind, Agreement> found = new EnumMap<>(Agreement.Kind.class);
        for (Agreement agreement : agreements.findByCustomerIdOrderByKindAscRevisionDesc(customerId)) {
            if (agreement.inForce(today)) {
                found.putIfAbsent(agreement.getKind(), agreement);
            }
        }
        return found;
    }

    /** Everything activation needs that is not there yet, in words for the back office. */
    List<String> activationMissing(Customer customer) {
        List<String> missing = new ArrayList<>();
        if (BEFORE_KYC.contains(customer.getStatus())) {
            missing.add("KYC verified");
        }
        if (!hasNeedsProfile(customer.getId())) {
            missing.add("Needs profile");
        }
        if (customer.getRmUserId() == null) {
            missing.add("Relationship manager assigned");
        }
        if (customer.getEngineerUserId() == null) {
            missing.add("Technical sales engineer assigned");
        }
        if (customer.getPaymentTerms() == null) {
            missing.add("Payment terms chosen by the customer");
        }
        Map<Agreement.Kind, Agreement> inForce = inForce(customer.getId());
        for (Agreement.Kind kind : Agreement.Kind.values()) {
            if (!inForce.containsKey(kind)) {
                missing.add(kind.title() + " signed and verified");
            }
        }
        return missing;
    }

    /** The RFQ gate (ST-08.3): KYC verified, NDA and MSA signed and in force, account active. */
    GateResult rfqAccess(Customer customer) {
        if (customer == null || BEFORE_KYC.contains(customer.getStatus())) {
            return GateResult.fail("KYC_NOT_VERIFIED", "RFQs open once your KYC is verified");
        }
        if (customer.getStatus() == CustomerStatus.SUSPENDED || customer.getStatus() == CustomerStatus.BLACKLISTED) {
            return GateResult.fail("CUSTOMER_NOT_ACTIVE", "This customer account is not active");
        }
        LocalDate today = today();
        List<Agreement> all = agreements.findByCustomerIdOrderByKindAscRevisionDesc(customer.getId());
        Map<Agreement.Kind, Agreement> inForce = inForce(customer.getId());
        List<String> notInForce = new ArrayList<>();
        boolean expired = false;
        for (Agreement.Kind kind : Agreement.Kind.values()) {
            if (!inForce.containsKey(kind)) {
                notInForce.add(kind.title());
                expired |= all.stream().anyMatch(agreement -> agreement.getKind() == kind && (agreement.getStatus()
                        == Agreement.Status.EXPIRED || (agreement.getStatus() == Agreement.Status.VERIFIED
                        && agreement.getValidUntil() != null && !today.isBefore(agreement.getValidUntil()))));
            }
        }
        if (!notInForce.isEmpty()) {
            return expired
                    ? GateResult.fail("AGREEMENT_EXPIRED", "RFQs are paused until the renewed agreement is signed",
                            notInForce)
                    : GateResult.fail("AGREEMENTS_NOT_SIGNED", "RFQs open once the NDA and MSA are signed",
                            notInForce);
        }
        if (!MAY_RAISE_RFQ.contains(customer.getStatus())) {
            return GateResult.fail("ACCOUNT_NOT_ACTIVE", "RFQs open once factoryHub activates your account");
        }
        return GateResult.pass();
    }
}

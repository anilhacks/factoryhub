package com.efactory.hub.vendor.internal;

import com.efactory.hub.workflow.Gate;
import com.efactory.hub.workflow.GateResult;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** Gates the Vendor module owns (ST-02.2). */
@Configuration(proxyBeanMethods = false)
class VendorGates {

    /** Vendor statuses in which live jobs may be placed (FR-WF-02: no live job for an unapproved vendor). */
    static final Set<VendorStatus> APPROVED_FOR_JOBS = EnumSet.of(VendorStatus.ACTIVE, VendorStatus.PILOT_ORDER,
            VendorStatus.APPROVED_ACTIVE_VENDOR);

    @Bean
    Gate vendorApplicationComplete(VendorRepository vendors, VendorRules rules) {
        return gate("vendor-application-complete", recordId -> {
            List<String> missing = rules.missing(vendors.findById(recordId).orElseThrow());
            return missing.isEmpty() ? GateResult.pass()
                    : GateResult.fail("APPLICATION_INCOMPLETE", "Complete the application first", missing);
        });
    }

    @Bean
    Gate vendorScreeningComplete(VendorRepository vendors, VendorRules rules) {
        return gate("vendor-screening-complete", recordId -> {
            List<String> open = rules.screeningOpen(vendors.findById(recordId).orElseThrow());
            return open.isEmpty() ? GateResult.pass()
                    : GateResult.fail("SCREENING_INCOMPLETE", "Desk screening is not finished", open);
        });
    }

    /** Hard gate for the Order and Production modules (FR-WF-02). */
    @Bean
    Gate vendorApprovedForJobs(VendorRepository vendors) {
        return gate("vendor-approved-for-jobs", recordId -> {
            VendorStatus status = vendors.findById(recordId).map(Vendor::getStatus).orElse(null);
            return status != null && APPROVED_FOR_JOBS.contains(status) ? GateResult.pass()
                    : GateResult.fail("VENDOR_NOT_APPROVED", "This vendor is not approved for live jobs");
        });
    }

    @Bean
    Gate vendorRateCardComplete(VendorValidationRules rules) {
        return gate("vendor-rate-card-complete", recordId -> {
            List<String> missing = rules.rateCardMissing(recordId);
            return missing.isEmpty() ? GateResult.pass()
                    : GateResult.fail("RATE_CARD_INCOMPLETE", "Complete the rate card first", missing);
        });
    }

    @Bean
    Gate vendorAgreementsInForce(VendorValidationRules rules) {
        return gate("vendor-agreements-in-force", recordId -> {
            List<String> missing = rules.agreementsMissing(recordId);
            return missing.isEmpty() ? GateResult.pass()
                    : GateResult.fail("AGREEMENTS_NOT_SIGNED", "All four agreements must be signed and verified",
                            missing);
        });
    }

    @Bean
    Gate vendorReadyToActivate(VendorValidationRules rules) {
        return gate("vendor-ready-to-activate", recordId -> {
            List<String> missing = rules.activationMissing(recordId);
            return missing.isEmpty() ? GateResult.pass()
                    : GateResult.fail("ACTIVATION_INCOMPLETE", "The vendor cannot be activated yet", missing);
        });
    }

    private static Gate gate(String name, Function<UUID, GateResult> check) {
        return new Gate() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public GateResult check(UUID recordId) {
                return check.apply(recordId);
            }
        };
    }
}

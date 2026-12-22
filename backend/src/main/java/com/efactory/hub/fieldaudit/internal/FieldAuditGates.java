package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.workflow.Gate;
import com.efactory.hub.workflow.GateResult;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** Gates the Field audit module owns; each is checked on the vendor (ST-02.2). */
@Configuration(proxyBeanMethods = false)
class FieldAuditGates {

    @Bean
    Gate vendorSiteAuditComplete(FieldAuditRules rules) {
        return gate("vendor-site-audit-complete", vendorId -> rules.open(vendorId, Audit.Kind.SITE)
                .map(audit -> result(rules.siteMissing(audit), "SITE_AUDIT_INCOMPLETE",
                        "The site visit is not complete"))
                .orElseGet(() -> GateResult.fail("NO_SITE_VISIT", "No site visit is scheduled")));
    }

    @Bean
    Gate vendorInfrastructurePassed(FieldAuditRules rules) {
        return gate("vendor-infrastructure-passed", vendorId -> rules.latest(vendorId, Audit.Kind.SITE)
                .map(audit -> result(rules.infrastructureMissing(audit), "INFRASTRUCTURE_NOT_PASSED",
                        "The infrastructure checklist has not passed"))
                .orElseGet(() -> GateResult.fail("NO_SITE_VISIT", "No site visit was made")));
    }

    @Bean
    Gate vendorTechnicalAuditPassed(FieldAuditRules rules) {
        return gate("vendor-technical-audit-passed", vendorId -> rules.open(vendorId, Audit.Kind.TECHNICAL)
                .map(audit -> result(rules.technicalMissing(audit), "TECHNICAL_AUDIT_NOT_PASSED",
                        "The technical audit has not passed"))
                .orElseGet(() -> GateResult.fail("NO_TECHNICAL_AUDIT", "No technical audit is scheduled")));
    }

    private static GateResult result(List<String> missing, String code, String message) {
        return missing.isEmpty() ? GateResult.pass() : GateResult.fail(code, message, missing);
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

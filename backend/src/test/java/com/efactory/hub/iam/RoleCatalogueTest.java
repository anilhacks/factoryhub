package com.efactory.hub.iam;

import com.efactory.hub.iam.internal.RoleCatalogueProperties;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class RoleCatalogueTest {

    private static RoleDefinition role(String code, Audience audience, boolean twoFactor, String... grantableBy) {
        return new RoleDefinition(code, code, audience, false, twoFactor, List.of(grantableBy), List.of());
    }

    @Test
    void rejectsDuplicateCodes() {
        var properties = new RoleCatalogueProperties(List.of(
                role("CUSTOMER_ADMIN", Audience.CUSTOMER, false),
                role("CUSTOMER_ADMIN", Audience.CUSTOMER, false)));
        assertThatIllegalStateException().isThrownBy(() -> new RoleCatalogue(properties))
                .withMessageContaining("duplicate role code CUSTOMER_ADMIN");
    }

    @Test
    void rejectsGrantableByUnknownRole() {
        var properties = new RoleCatalogueProperties(List.of(
                role("CUSTOMER_ADMIN", Audience.CUSTOMER, false, "NO_SUCH_ROLE")));
        assertThatIllegalStateException().isThrownBy(() -> new RoleCatalogue(properties))
                .withMessageContaining("unknown role NO_SUCH_ROLE");
    }

    @Test
    void grantsOnlyToListedGranters() {
        var catalogue = new RoleCatalogue(new RoleCatalogueProperties(List.of(
                role("CUSTOMER_SUPER_ADMIN", Audience.CUSTOMER, false, "CUSTOMER_SUPER_ADMIN"),
                role("CUSTOMER_ADMIN", Audience.CUSTOMER, false, "CUSTOMER_SUPER_ADMIN"))));

        assertThat(catalogue.canGrant(Set.of("CUSTOMER_SUPER_ADMIN"), "CUSTOMER_ADMIN")).isTrue();
        assertThat(catalogue.canGrant(Set.of("CUSTOMER_ADMIN"), "CUSTOMER_ADMIN")).isFalse();
        assertThat(catalogue.canGrant(Set.of("CUSTOMER_SUPER_ADMIN"), "UNKNOWN")).isFalse();
    }

    @Test
    void reportsTwoFactorRequirement() {
        var catalogue = new RoleCatalogue(new RoleCatalogueProperties(List.of(
                role("FACTORY_HUB_ADMIN", Audience.FACTORY_HUB, true),
                role("FACTORY_HUB_SALES", Audience.FACTORY_HUB, false))));

        assertThat(catalogue.requiresTwoFactor(Set.of("FACTORY_HUB_SALES"))).isFalse();
        assertThat(catalogue.requiresTwoFactor(Set.of("FACTORY_HUB_SALES", "FACTORY_HUB_ADMIN"))).isTrue();
    }
}

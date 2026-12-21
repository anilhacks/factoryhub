package com.efactory.hub.iam.internal;

import com.efactory.hub.iam.RoleDefinition;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/** Binds the role catalogue from {@code roles.yml} (prefix {@code factoryhub.iam}). */
@Validated
@ConfigurationProperties("factoryhub.iam")
public record RoleCatalogueProperties(@NotEmpty List<@Valid RoleDefinition> roles) {
}

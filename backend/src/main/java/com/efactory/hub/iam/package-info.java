/**
 * Identity &amp; access module: factoryHub's own user management, with no external identity
 * provider. Covers emailed registration links, invitations, sign-up, passwords (Argon2id),
 * OTP by the user's chosen channel, platform-issued JWTs, the static role catalogue loaded
 * from {@code roles.yml}, role assignment and two-factor sign-in.
 * <p>
 * Public API: {@link com.efactory.hub.iam.RoleCatalogue}, {@link com.efactory.hub.iam.RoleDefinition},
 * {@link com.efactory.hub.iam.Audience}. PostgreSQL schema: iam.
 */
@ApplicationModule(displayName = "Identity & access")
package com.efactory.hub.iam;

import org.springframework.modulith.ApplicationModule;

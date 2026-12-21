package com.efactory.hub.iam.account;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** One catalogue role held by a user (iam.user_role). */
@Embeddable
public class RoleGrant {

    @Column(name = "role_code", nullable = false)
    private String roleCode;

    @Column(name = "granted_at", nullable = false)
    private Instant grantedAt;

    @Column(name = "granted_by")
    private UUID grantedBy;

    protected RoleGrant() {
    }

    public RoleGrant(String roleCode, Instant grantedAt, UUID grantedBy) {
        this.roleCode = roleCode;
        this.grantedAt = grantedAt;
        this.grantedBy = grantedBy;
    }

    public String getRoleCode() {
        return roleCode;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof RoleGrant grant && Objects.equals(roleCode, grant.roleCode);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(roleCode);
    }
}

package com.efactory.hub.iam.account;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.RoleCatalogue;
import com.efactory.hub.iam.RoleDefinition;
import com.efactory.hub.iam.internal.AuthMessages;
import com.efactory.hub.iam.internal.IamProperties;
import com.efactory.hub.iam.link.LinkPurpose;
import com.efactory.hub.iam.link.LinkService;
import com.efactory.hub.iam.signin.TokenService;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.text.Normalise;
import com.efactory.hub.shared.web.BusinessException;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Customer and vendor admins manage the users of their own company (ST-01.4, FR-RBAC-01). Each user
 * holds exactly one role of the company's type; who may assign which role comes from {@code roles.yml}
 * (an account owner may assign any, an admin only the user role). Every company keeps at least one
 * account owner. Users never see or change another company's users.
 */
@Service
public class TeamService {

    private final UserAccountRepository users;
    private final RoleCatalogue catalogue;
    private final LinkService links;
    private final TokenService tokens;
    private final IamProperties properties;
    private final AuthMessages messages;
    private final AuditTrail audit;

    TeamService(UserAccountRepository users, RoleCatalogue catalogue, LinkService links, TokenService tokens,
            IamProperties properties, AuthMessages messages, AuditTrail audit) {
        this.users = users;
        this.catalogue = catalogue;
        this.links = links;
        this.tokens = tokens;
        this.properties = properties;
        this.messages = messages;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<TeamMemberView> list() {
        Company company = callerCompany();
        return users.findByTenantIdOrderByDisplayName(company.tenantId()).stream().map(this::view).toList();
    }

    /** Roles the caller may give to someone in their company. */
    @Transactional(readOnly = true)
    public List<AssignableRole> assignableRoles() {
        Company company = callerCompany();
        return catalogue.all().stream()
                .filter(role -> role.audience() == company.audience())
                .filter(role -> catalogue.canGrant(Caller.roles(), role.code()))
                .map(role -> new AssignableRole(role.code(), role.name()))
                .toList();
    }

    @Transactional
    public TeamMemberView invite(String rawEmail, String rawName, String rawMobile, String role) {
        Company company = callerCompany();
        String email = Normalise.email(rawEmail);
        String displayName = rawName == null ? "" : rawName.trim();
        if (displayName.isEmpty()) {
            throw new BusinessException("FIELD_REQUIRED", HttpStatus.BAD_REQUEST, "Name is required");
        }
        requireGrantable(company, role);
        if (users.existsByEmail(email)) {
            throw new BusinessException("EMAIL_ALREADY_REGISTERED", HttpStatus.CONFLICT,
                    "This email already has a factoryHub account");
        }
        UserAccount user = new UserAccount(email, displayName, company.audience(), company.tenantId(),
                AccountStatus.INVITED);
        if (rawMobile != null && !rawMobile.isBlank()) {
            user.setMobile(Normalise.indianMobile(rawMobile));
        }
        user.grant(role, company.userId(), Instant.now());
        users.saveAndFlush(user);
        sendLink(user, company);
        audit.record("TEAM_USER_INVITED", "user_account", user.getId(), company.tenantId(), null, user.auditView());
        return view(user);
    }

    /** Replaces the user's single role; their sessions end so the change applies at once. */
    @Transactional
    public TeamMemberView setRole(UUID userId, String role) {
        Company company = callerCompany();
        UserAccount user = member(company, userId);
        if (user.getId().equals(company.userId())) {
            throw new BusinessException("CANNOT_CHANGE_OWN_ROLE", HttpStatus.CONFLICT,
                    "Ask another account owner to change your role");
        }
        String current = user.roleCodes().stream().findFirst().orElse(null);
        if (role.equals(current)) {
            return view(user);
        }
        requireGrantable(company, role);
        if (current != null) {
            requireGrantable(company, current);
            if (current.equals(ownerRole(company.audience()))) {
                requireAnotherOwner(company, user);
            }
        }
        Map<String, Object> before = user.auditView();
        if (current != null) {
            user.revoke(current);
        }
        user.grant(role, company.userId(), Instant.now());
        audit.record("ROLES_CHANGED", "user_account", user.getId(), company.tenantId(), before, user.auditView());
        tokens.endAllSessions(user.getId());
        return view(user);
    }

    @Transactional
    public TeamMemberView setActive(UUID userId, boolean active) {
        Company company = callerCompany();
        UserAccount user = member(company, userId);
        String role = user.roleCodes().stream().findFirst().orElse(null);
        if (role != null) {
            requireGrantable(company, role);
        }
        Map<String, Object> before = user.auditView();
        if (!active) {
            if (user.getStatus() == AccountStatus.DEACTIVATED) {
                return view(user);
            }
            if (user.getId().equals(company.userId())) {
                throw new BusinessException("CANNOT_DEACTIVATE_SELF", HttpStatus.CONFLICT,
                        "You cannot deactivate your own account");
            }
            if (ownerRole(company.audience()).equals(role)) {
                requireAnotherOwner(company, user);
            }
            user.setStatus(AccountStatus.DEACTIVATED);
            links.supersedeUserLinks(user.getId(), LinkPurpose.TEAM_INVITATION);
            tokens.endAllSessions(user.getId());
            audit.record("USER_DEACTIVATED", "user_account", user.getId(), company.tenantId(), before,
                    user.auditView());
        } else {
            if (user.getStatus() != AccountStatus.DEACTIVATED) {
                return view(user);
            }
            user.setStatus(user.getPasswordHash() == null ? AccountStatus.INVITED : AccountStatus.ACTIVE);
            audit.record("USER_REACTIVATED", "user_account", user.getId(), company.tenantId(), before,
                    user.auditView());
        }
        return view(user);
    }

    @Transactional
    public TeamMemberView resendLink(UUID userId) {
        Company company = callerCompany();
        UserAccount user = member(company, userId);
        if (user.getStatus() != AccountStatus.INVITED) {
            throw new BusinessException("USER_ALREADY_SET_UP", HttpStatus.CONFLICT,
                    "This user has already set a password");
        }
        sendLink(user, company);
        audit.record("TEAM_LINK_RESENT", "user_account", user.getId(), company.tenantId(), null, null);
        return view(user);
    }

    private void sendLink(UserAccount user, Company company) {
        Duration ttl = properties.links().invitationTtl();
        String token = links.issue(LinkPurpose.TEAM_INVITATION, company.audience(), user.getEmail(), null,
                user.getId(), ttl);
        String inviter = users.findById(company.userId()).map(UserAccount::getDisplayName).orElse("Your admin");
        messages.teamInvitation(user.getEmail(), user.getDisplayName(), inviter, token, ttl);
    }

    private void requireAnotherOwner(Company company, UserAccount user) {
        if (user.getStatus() != AccountStatus.DEACTIVATED
                && users.countActiveHoldersInTenant(ownerRole(company.audience()), company.tenantId()) <= 1) {
            throw new BusinessException("LAST_SUPER_ADMIN", HttpStatus.CONFLICT,
                    "Your company must keep at least one account owner");
        }
    }

    private void requireGrantable(Company company, String role) {
        RoleDefinition definition = catalogue.find(role).orElseThrow(() -> new BusinessException("ROLE_UNKNOWN",
                HttpStatus.BAD_REQUEST, "Unknown role " + role));
        if (definition.audience() != company.audience()) {
            throw new BusinessException("ROLE_AUDIENCE_MISMATCH", HttpStatus.BAD_REQUEST,
                    role + " is not a role for your company");
        }
        if (!catalogue.canGrant(Caller.roles(), role)) {
            throw new BusinessException("ROLE_NOT_GRANTABLE", HttpStatus.FORBIDDEN,
                    "You are not allowed to assign or change " + definition.name());
        }
    }

    /** Another company's user is reported as not found, so IDs reveal nothing. */
    private UserAccount member(Company company, UUID userId) {
        return users.findById(userId).filter(user -> company.tenantId().equals(user.getTenantId()))
                .orElseThrow(() -> new BusinessException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "User not found"));
    }

    private static Company callerCompany() {
        Caller.requirePermission(Permissions.TEAM_MANAGE);
        Audience audience = Caller.audience().orElseThrow(Caller::forbidden);
        if (audience != Audience.CUSTOMER && audience != Audience.VENDOR) {
            throw Caller.forbidden();
        }
        return new Company(audience, Caller.requireTenant(audience), Caller.requireUserId());
    }

    static String ownerRole(Audience audience) {
        return audience == Audience.CUSTOMER ? "CUSTOMER_SUPER_ADMIN" : "VENDOR_SUPER_ADMIN";
    }

    private TeamMemberView view(UserAccount user) {
        String role = user.roleCodes().stream().findFirst().orElse(null);
        String roleName = role == null ? null : catalogue.find(role).map(RoleDefinition::name).orElse(role);
        return new TeamMemberView(user.getId(), user.getEmail(), user.getDisplayName(), user.getMobile(),
                user.getStatus(), role, roleName, user.getCreatedAt());
    }

    private record Company(Audience audience, UUID tenantId, UUID userId) {
    }

    @Schema(requiredProperties = {"id", "email", "displayName", "status", "createdAt"})
    public record TeamMemberView(UUID id, String email, String displayName, String mobile, AccountStatus status,
            String role, String roleName, Instant createdAt) {
    }

    @Schema(requiredProperties = {"code", "name"})
    public record AssignableRole(String code, String name) {
    }
}

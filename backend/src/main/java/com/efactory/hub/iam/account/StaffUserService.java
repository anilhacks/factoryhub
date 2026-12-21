package com.efactory.hub.iam.account;

import io.swagger.v3.oas.annotations.media.Schema;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.RoleCatalogue;
import com.efactory.hub.iam.RoleDefinition;
import com.efactory.hub.iam.internal.AuthMessages;
import com.efactory.hub.iam.internal.CallerRoles;
import com.efactory.hub.iam.internal.IamProperties;
import com.efactory.hub.iam.link.LinkPurpose;
import com.efactory.hub.iam.link.LinkService;
import com.efactory.hub.iam.signin.TokenService;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.security.CurrentActor;
import com.efactory.hub.shared.text.Normalise;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * factoryHub staff accounts (ST-01.8). An admin creates the account with its roles; the new user gets
 * an emailed link to set a password. Roles can be granted only as {@code roles.yml} allows, and the
 * last System Admin cannot be removed or deactivated.
 */
@Service
public class StaffUserService {

    static final String SUPER_ADMIN = "FACTORY_HUB_SUPER_ADMIN";

    private final UserAccountRepository users;
    private final RoleCatalogue catalogue;
    private final LinkService links;
    private final TokenService tokens;
    private final IamProperties properties;
    private final AuthMessages messages;
    private final AuditTrail audit;

    StaffUserService(UserAccountRepository users, RoleCatalogue catalogue, LinkService links, TokenService tokens,
            IamProperties properties, AuthMessages messages, AuditTrail audit) {
        this.users = users;
        this.catalogue = catalogue;
        this.links = links;
        this.tokens = tokens;
        this.properties = properties;
        this.messages = messages;
        this.audit = audit;
    }

    @Transactional
    public StaffUserView create(NewStaffUser request) {
        requirePermission();
        String email = Normalise.email(request.email());
        String displayName = request.displayName() == null ? "" : request.displayName().trim();
        if (displayName.isEmpty()) {
            throw new BusinessException("FIELD_REQUIRED", HttpStatus.BAD_REQUEST, "Name is required");
        }
        Set<String> roles = Set.copyOf(request.roles() == null ? List.of() : request.roles());
        if (roles.isEmpty()) {
            throw new BusinessException("ROLE_REQUIRED", HttpStatus.BAD_REQUEST, "Choose at least one role");
        }
        Set<String> callerRoles = CallerRoles.roles();
        roles.forEach(role -> requireGrantable(callerRoles, role));
        if (users.existsByEmail(email)) {
            throw new BusinessException("EMAIL_ALREADY_REGISTERED", HttpStatus.CONFLICT,
                    "This email already has an factoryHub account");
        }
        Instant now = Instant.now();
        UUID actor = CurrentActor.userId().orElse(null);
        UserAccount user = new UserAccount(email, displayName, Audience.FACTORY_HUB, null, AccountStatus.INVITED);
        if (request.mobile() != null && !request.mobile().isBlank()) {
            user.setMobile(Normalise.indianMobile(request.mobile()));
        }
        roles.forEach(role -> user.grant(role, actor, now));
        users.saveAndFlush(user);
        sendSetUpLink(user);
        audit.record("STAFF_USER_CREATED", "user_account", user.getId(), null, null, user.auditView());
        return view(user);
    }

    /** Creates the first System Admin at start-up; see {@link BootstrapSuperAdmin}. */
    @Transactional
    public void bootstrap(String rawEmail) {
        String email = Normalise.email(rawEmail);
        UserAccount existing = users.findByEmail(email).orElse(null);
        if (existing != null) {
            // Until the first admin has set a password, every start sends a fresh link (the old one stops working).
            if (existing.getStatus() == AccountStatus.INVITED) {
                sendSetUpLink(existing);
            }
            return;
        }
        if (users.countActiveHolders(SUPER_ADMIN) > 0) {
            return;
        }
        Instant now = Instant.now();
        UserAccount user = new UserAccount(email, "System Admin", Audience.FACTORY_HUB, null, AccountStatus.INVITED);
        user.grant(SUPER_ADMIN, null, now);
        users.saveAndFlush(user);
        sendSetUpLink(user);
        audit.recordSystem("STAFF_USER_BOOTSTRAPPED", "user_account", user.getId(), null, null, user.auditView());
    }

    @Transactional(readOnly = true)
    public List<StaffUserView> list() {
        requirePermission();
        return users.findByAudienceOrderByDisplayName(Audience.FACTORY_HUB).stream().map(StaffUserService::view)
                .toList();
    }

    /** Replaces a staff user's roles. Their sessions end so the change applies at once. */
    @Transactional
    public StaffUserView setRoles(UUID userId, List<String> newRoles) {
        requirePermission();
        UserAccount user = staffUser(userId);
        Set<String> target = Set.copyOf(newRoles == null ? List.of() : newRoles);
        if (target.isEmpty()) {
            throw new BusinessException("ROLE_REQUIRED", HttpStatus.BAD_REQUEST,
                    "Choose at least one role, or deactivate the user");
        }
        Set<String> current = user.roleCodes();
        Set<String> changed = new HashSet<>(target);
        changed.addAll(current);
        changed.removeIf(role -> target.contains(role) && current.contains(role));
        if (changed.isEmpty()) {
            return view(user);
        }
        Set<String> callerRoles = CallerRoles.roles();
        changed.forEach(role -> requireGrantable(callerRoles, role));
        if (current.contains(SUPER_ADMIN) && !target.contains(SUPER_ADMIN)) {
            requireAnotherSuperAdmin(user);
        }
        Map<String, Object> before = user.auditView();
        Instant now = Instant.now();
        UUID actor = CurrentActor.userId().orElse(null);
        current.stream().filter(role -> !target.contains(role)).forEach(user::revoke);
        target.stream().filter(role -> !current.contains(role)).forEach(role -> user.grant(role, actor, now));
        audit.record("ROLES_CHANGED", "user_account", user.getId(), null, before, user.auditView());
        tokens.endAllSessions(user.getId());
        return view(user);
    }

    /** Deactivates (sessions end at once) or reactivates a staff user. */
    @Transactional
    public StaffUserView setActive(UUID userId, boolean active) {
        requirePermission();
        UserAccount user = staffUser(userId);
        Map<String, Object> before = user.auditView();
        if (!active) {
            if (user.getStatus() == AccountStatus.DEACTIVATED) {
                return view(user);
            }
            if (CurrentActor.userId().filter(user.getId()::equals).isPresent()) {
                throw new BusinessException("CANNOT_DEACTIVATE_SELF", HttpStatus.CONFLICT,
                        "You cannot deactivate your own account");
            }
            if (user.roleCodes().contains(SUPER_ADMIN)) {
                requireAnotherSuperAdmin(user);
            }
            user.setStatus(AccountStatus.DEACTIVATED);
            links.supersedeUserLinks(user.getId(), LinkPurpose.STAFF_INVITATION);
            tokens.endAllSessions(user.getId());
            audit.record("USER_DEACTIVATED", "user_account", user.getId(), null, before, user.auditView());
        } else {
            if (user.getStatus() != AccountStatus.DEACTIVATED) {
                return view(user);
            }
            user.setStatus(user.getPasswordHash() == null ? AccountStatus.INVITED : AccountStatus.ACTIVE);
            audit.record("USER_REACTIVATED", "user_account", user.getId(), null, before, user.auditView());
        }
        return view(user);
    }

    /** Sends a new set-up link to a staff user who has not set a password yet. */
    @Transactional
    public StaffUserView resendSetUpLink(UUID userId) {
        requirePermission();
        UserAccount user = staffUser(userId);
        if (user.getStatus() != AccountStatus.INVITED) {
            throw new BusinessException("USER_ALREADY_SET_UP", HttpStatus.CONFLICT,
                    "This user has already set a password");
        }
        sendSetUpLink(user);
        audit.record("STAFF_SETUP_LINK_RESENT", "user_account", user.getId(), null, null, null);
        return view(user);
    }

    private void sendSetUpLink(UserAccount user) {
        Duration ttl = properties.links().invitationTtl();
        String token = links.issue(LinkPurpose.STAFF_INVITATION, Audience.FACTORY_HUB, user.getEmail(), null,
                user.getId(), ttl);
        messages.staffInvitation(user.getEmail(), user.getDisplayName(), token, ttl);
    }

    private void requireAnotherSuperAdmin(UserAccount user) {
        if (user.getStatus() != AccountStatus.DEACTIVATED && users.countActiveHolders(SUPER_ADMIN) <= 1) {
            throw new BusinessException("LAST_SUPER_ADMIN", HttpStatus.CONFLICT,
                    "At least one System Admin must remain");
        }
    }

    private void requireGrantable(Set<String> callerRoles, String role) {
        RoleDefinition definition = catalogue.find(role).orElseThrow(() -> new BusinessException("ROLE_UNKNOWN",
                HttpStatus.BAD_REQUEST, "Unknown role " + role));
        if (definition.audience() != Audience.FACTORY_HUB) {
            throw new BusinessException("ROLE_AUDIENCE_MISMATCH", HttpStatus.BAD_REQUEST,
                    role + " is not an factoryHub staff role");
        }
        if (!catalogue.canGrant(callerRoles, role)) {
            throw new BusinessException("ROLE_NOT_GRANTABLE", HttpStatus.FORBIDDEN,
                    "You are not allowed to assign " + role);
        }
    }

    private UserAccount staffUser(UUID userId) {
        return users.findById(userId).filter(user -> user.getAudience() == Audience.FACTORY_HUB)
                .orElseThrow(() -> new BusinessException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "User not found"));
    }

    private static void requirePermission() {
        if (!CallerRoles.hasPermission(Permissions.STAFF_USER_MANAGE)) {
            throw new BusinessException("FORBIDDEN", HttpStatus.FORBIDDEN, "You are not allowed to do this");
        }
    }

    static StaffUserView view(UserAccount user) {
        return new StaffUserView(user.getId(), user.getEmail(), user.getDisplayName(), user.getMobile(),
                user.getStatus(), user.roleCodes().stream().sorted().toList(), user.isTotpEnabled(),
                user.getCreatedAt());
    }

    public record NewStaffUser(String email, String displayName, String mobile, List<String> roles) {
    }

    @Schema(requiredProperties = {"id", "email", "displayName", "status", "roles", "twoFactorEnabled", "createdAt"})
    public record StaffUserView(UUID id, String email, String displayName, String mobile, AccountStatus status,
            List<String> roles, boolean twoFactorEnabled, Instant createdAt) {
    }
}

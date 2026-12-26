package com.efactory.hub.iam;

import com.efactory.hub.iam.account.AccountStatus;
import com.efactory.hub.iam.account.UserAccount;
import com.efactory.hub.iam.account.UserAccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Contact details of users, for other modules that notify them. */
@Service
public class UserDirectory {

    private final UserAccountRepository users;
    private final RoleCatalogue catalogue;

    UserDirectory(UserAccountRepository users, RoleCatalogue catalogue) {
        this.users = users;
        this.catalogue = catalogue;
    }

    @Transactional(readOnly = true)
    public Optional<Contact> find(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        return users.findById(userId).map(UserDirectory::contact);
    }

    /** Active users holding any of the given roles, for example who an overdue task is escalated to. */
    @Transactional(readOnly = true)
    public List<Contact> activeWithAnyRole(Collection<String> roleCodes) {
        if (roleCodes.isEmpty()) {
            return List.of();
        }
        return users.findActiveWithAnyRole(roleCodes).stream().map(UserDirectory::contact).toList();
    }

    /** Active factoryHub staff whose roles grant this permission, for example who may audit a vendor. */
    @Transactional(readOnly = true)
    public List<Contact> activeStaffWithPermission(String permission) {
        return activeWithAnyRole(catalogue.all().stream()
                .filter(role -> role.audience() == Audience.FACTORY_HUB && role.permissions().contains(permission))
                .map(RoleDefinition::code)
                .toList());
    }

    /** Active users of a customer or vendor who may act for the company (holders of company:edit). */
    @Transactional(readOnly = true)
    public List<Contact> companyEditors(UUID tenantId) {
        return users.findByTenantIdOrderByDisplayName(tenantId).stream()
                .filter(user -> user.getStatus() == AccountStatus.ACTIVE)
                .filter(user -> catalogue.permissionsOf(user.roleCodes()).contains(Permissions.COMPANY_EDIT))
                .map(UserDirectory::contact)
                .toList();
    }

    /** Active factoryHub staff with the permissions their roles grant, for assigning tasks (D-73). */
    @Transactional(readOnly = true)
    public List<StaffMember> activeStaff() {
        return users.findByAudienceOrderByDisplayName(Audience.FACTORY_HUB).stream()
                .filter(user -> user.getStatus() == AccountStatus.ACTIVE)
                .map(user -> new StaffMember(user.getId(), user.getDisplayName(), user.getEmail(),
                        Set.copyOf(catalogue.permissionsOf(user.roleCodes()))))
                .toList();
    }

    private static Contact contact(UserAccount user) {
        return new Contact(user.getId(), user.getDisplayName(), user.getEmail(), user.getMobile());
    }

    public record Contact(UUID userId, String displayName, String email, String mobile) {
    }

    public record StaffMember(UUID userId, String displayName, String email, Set<String> permissions) {
    }
}

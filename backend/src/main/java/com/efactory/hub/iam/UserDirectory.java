package com.efactory.hub.iam;

import com.efactory.hub.iam.account.UserAccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/** Contact details of users, for other modules that notify them. */
@Service
public class UserDirectory {

    private final UserAccountRepository users;

    UserDirectory(UserAccountRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    public Optional<Contact> find(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        return users.findById(userId).map(user -> new Contact(user.getId(), user.getDisplayName(), user.getEmail()));
    }

    public record Contact(UUID userId, String displayName, String email) {
    }
}

package com.efactory.hub.iam.account;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Creates the first System Admin (FACTORY_HUB_SUPER_ADMIN) when none exists, from
 * {@code factoryhub.iam.bootstrap.super-admin-email}, and emails them a set-up link. Runs at every
 * start: while that person has not set a password yet, each start sends a fresh link; once any
 * System Admin exists and the bootstrap user is set up, it does nothing.
 */
@Component
class BootstrapSuperAdmin implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapSuperAdmin.class);

    private final StaffUserService staffUsers;
    private final String email;

    BootstrapSuperAdmin(StaffUserService staffUsers,
            @Value("${factoryhub.iam.bootstrap.super-admin-email:}") String email) {
        this.staffUsers = staffUsers;
        this.email = email;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email == null || email.isBlank()) {
            log.info("No bootstrap System Admin email set (factoryhub.iam.bootstrap.super-admin-email)");
            return;
        }
        staffUsers.bootstrap(email);
    }
}

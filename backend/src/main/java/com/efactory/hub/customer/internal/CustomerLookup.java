package com.efactory.hub.customer.internal;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Finding the customer a request is about, and who may act on it. */
@Component
class CustomerLookup {

    private final CustomerRepository customers;

    CustomerLookup(CustomerRepository customers) {
        this.customers = customers;
    }

    /** The signed-in customer user's own company. */
    Customer own() {
        UUID tenant = Caller.requireTenant(Audience.CUSTOMER);
        return customers.findById(tenant).orElseThrow(Caller::forbidden);
    }

    Customer byId(UUID customerId) {
        return customers.findById(customerId).orElseThrow(() -> new BusinessException("CUSTOMER_NOT_FOUND",
                HttpStatus.NOT_FOUND, "Customer not found"));
    }

    /** factoryHub staff who manage customers' profile, assignment, agreements and activation. */
    static void requireManager() {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(Permissions.CUSTOMER_MANAGE);
    }

    static boolean isManager() {
        return Caller.isStaff() && Caller.hasPermission(Permissions.CUSTOMER_MANAGE);
    }
}

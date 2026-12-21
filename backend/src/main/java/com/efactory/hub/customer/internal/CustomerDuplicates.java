package com.efactory.hub.customer.internal;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.CompanyDuplicateCheck;
import com.efactory.hub.shared.text.Normalise;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Duplicate customer check (ST-06.2): the same mobile number on an existing customer contact is a
 * certain duplicate and blocks; the same company name (ignoring case, punctuation and suffixes
 * such as "Pvt Ltd") is a likely duplicate and is flagged for Sales.
 */
@Component
class CustomerDuplicates implements CompanyDuplicateCheck {

    private final CustomerRepository customers;

    CustomerDuplicates(CustomerRepository customers) {
        this.customers = customers;
    }

    @Override
    public Audience audience() {
        return Audience.CUSTOMER;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Finding> find(String companyName, String mobile, String gstin) {
        if (mobile != null) {
            List<Customer> sameMobile = customers.findByContactMobile(mobile);
            if (!sameMobile.isEmpty()) {
                return Optional.of(new Finding(true, "A customer with this mobile number is already registered ("
                        + sameMobile.getFirst().getLeadNumber() + ")"));
            }
        }
        List<Customer> sameName = customers.findByCompanyNameKey(Normalise.companyKey(companyName));
        if (!sameName.isEmpty()) {
            Customer match = sameName.getFirst();
            return Optional.of(new Finding(false, "Similar name to " + match.getCompanyName() + " ("
                    + match.getLeadNumber() + ")"));
        }
        return Optional.empty();
    }
}

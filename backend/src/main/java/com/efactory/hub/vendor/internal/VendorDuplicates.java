package com.efactory.hub.vendor.internal;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.CompanyDuplicateCheck;
import com.efactory.hub.shared.text.Normalise;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Duplicate vendor check (FR-VO-01): the same GSTIN or the same contact mobile is a certain duplicate
 * and blocks; a similar company name is flagged for Vendor Management.
 */
@Component
class VendorDuplicates implements CompanyDuplicateCheck {

    private final VendorRepository vendors;

    VendorDuplicates(VendorRepository vendors) {
        this.vendors = vendors;
    }

    @Override
    public Audience audience() {
        return Audience.VENDOR;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Finding> find(String companyName, String mobile, String gstin) {
        if (gstin != null && vendors.findByGstin(gstin).isPresent()) {
            return Optional.of(new Finding(true, "A vendor with this GSTIN is already registered"));
        }
        if (mobile != null && !vendors.findByContactMobile(mobile).isEmpty()) {
            return Optional.of(new Finding(true, "A vendor with this mobile number is already registered"));
        }
        List<Vendor> sameName = vendors.findByCompanyNameKey(Normalise.companyKey(companyName));
        if (!sameName.isEmpty()) {
            return Optional.of(new Finding(false, "Similar name to " + sameName.getFirst().getCompanyName()));
        }
        return Optional.empty();
    }
}
